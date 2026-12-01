package app.tumplanner.server

import app.tumplanner.server.connectors.ArtemisConnector
import app.tumplanner.server.connectors.Connector
import app.tumplanner.server.connectors.NeedsReauth
import app.tumplanner.server.connectors.Pending
import app.tumplanner.server.connectors.TumLiveConnector
import app.tumplanner.server.connectors.TumOnlineConnector
import app.tumplanner.server.connectors.redactUrls
import app.tumplanner.shared.api.ConnectorInfo
import app.tumplanner.shared.api.Watch
import app.tumplanner.shared.model.Collections
import app.tumplanner.shared.model.ConnectorSource
import app.tumplanner.shared.model.ConnectorState
import app.tumplanner.shared.model.Source
import app.tumplanner.shared.model.encodeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.sql.Timestamp
import java.util.UUID
import javax.sql.DataSource
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** An on-demand call to a source failed. [reauth]: the user has to log in there again. */
class SourceUnavailable(
    message: String,
    val reauth: Boolean,
    cause: Throwable? = null,
) : Exception(message, cause)

class NotFound(
    msg: String,
) : Exception(msg)

class BadRequest(
    msg: String,
) : Exception(msg)

/**
 * Stores connector credentials (encrypted), runs syncs and keeps one `connector` status record per source.
 * Failure handling: `DEGRADED` with exponential backoff; 401/403 means `NEEDS_REAUTH` and no retries.
 */
class ConnectorService(
    private val db: DataSource,
    private val sync: SyncRepository,
    private val box: SecretBox,
    connectors: List<Connector>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val log = LoggerFactory.getLogger(ConnectorService::class.java)
    private val bySource = connectors.associateBy { it.source }

    fun supported(): Set<Source> = bySource.keys

    fun list(user: UUID): List<ConnectorInfo> {
        val rows =
            db.tx { c ->
                c.prepareStatement("SELECT source, state, last_success, last_error FROM app.connector WHERE user_id = ?").use { st ->
                    st.setObject(1, user)
                    st.executeQuery().use { rs ->
                        buildMap {
                            while (rs.next()) {
                                put(
                                    Source.valueOf(rs.getString(1)),
                                    ConnectorInfo(
                                        Source.valueOf(rs.getString(1)),
                                        ConnectorState.valueOf(rs.getString(2)),
                                        rs.getTimestamp(3)?.time,
                                        rs.getString(4),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        return bySource.keys.sorted().map { s ->
            rows[s]?.let { if (s == Source.ARTEMIS) it.copy(courses = artemisCourses(user)) else it }
                ?: ConnectorInfo(s, ConnectorState.NOT_CONNECTED)
        }
    }

    private fun artemisCourses(user: UUID): Map<String, String> {
        val connector = bySource[Source.ARTEMIS] as? ArtemisConnector ?: return emptyMap()
        val sealed = secretOf(user, Source.ARTEMIS) ?: return emptyMap()
        return runCatching { connector.courses(box.open(sealed, aad(user, Source.ARTEMIS))) }.getOrDefault(emptyMap())
    }

    /**
     * Sets [courseId]'s Artemis calendar link, or removes it when [url] is null or blank, keeping the other courses'
     * links. Removing the last one disconnects Artemis.
     */
    @Suppress("ThrowsCount") // one bad-input check each
    suspend fun setArtemisLink(
        user: UUID,
        courseId: String,
        url: String?,
    ): ConnectorInfo {
        val connector = bySource[Source.ARTEMIS] as? ArtemisConnector ?: throw BadRequest("Artemis is not enabled")
        val id = courseId.trim().takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) } ?: throw BadRequest("bad course id")
        val link = url?.trim()?.takeIf { it.isNotEmpty() }
        link?.let { l -> connector.problem(l)?.let { throw BadRequest(it) } }
        val old = secretOf(user, Source.ARTEMIS)?.let { runCatching { box.open(it, aad(user, Source.ARTEMIS)) }.getOrNull() }
        val secret = connector.withCourse(old, id, link)
        if (secret.isEmpty()) {
            disconnect(user, Source.ARTEMIS)
            return list(user).first { it.source == Source.ARTEMIS }
        }
        return connect(user, Source.ARTEMIS, secret)
    }

    /** Validates and stores [secret], then syncs once right away. */
    suspend fun connect(
        user: UUID,
        source: Source,
        secret: String,
    ): ConnectorInfo {
        val connector = bySource[source] ?: throw BadRequest("unsupported source $source")
        connector.validate(secret)?.let { throw BadRequest(it) }
        store(user, source, connector.normalize(secret))
        run(user, source)
        return list(user).first { it.source == source }
    }

    /**
     * Asks TUMonline for a token for [tumId] and stores it as `PENDING`. The scheduler keeps checking it;
     * once the user confirms it in TUMonline the next run succeeds. The token never leaves the server.
     */
    suspend fun requestTumOnlineToken(
        user: UUID,
        tumId: String,
    ): ConnectorInfo {
        val id = tumId.trim().lowercase()
        if (!TumOnlineConnector.TUM_ID.matches(id)) throw BadRequest("TUM ID looks like ab12cde")
        val connector = bySource[Source.TUMONLINE] as? TumOnlineConnector ?: throw BadRequest("TUMonline token API not enabled")
        val token = connector.requestToken(id, TOKEN_NAME)
        store(user, Source.TUMONLINE, token)
        record(user, connector, Pending("Confirm the token \"$TOKEN_NAME\" in TUMonline (Token-Verwaltung)"))
        return list(user).first { it.source == Source.TUMONLINE }
    }

    private fun store(
        user: UUID,
        source: Source,
        secret: String,
    ) {
        val sealed = box.seal(secret, aad(user, source))
        db.tx { c ->
            c
                .prepareStatement(
                    """
                    INSERT INTO app.connector (user_id, source, secret, state, failures, next_run_at, last_error)
                    VALUES (?, ?, ?, 'OK', 0, now(), NULL)
                    ON CONFLICT (user_id, source) DO UPDATE
                    SET secret = EXCLUDED.secret, state = 'OK', failures = 0, next_run_at = now(), last_error = NULL
                    """.trimIndent(),
                ).use {
                    it.setObject(1, user)
                    it.setString(2, source.name)
                    it.setBytes(3, sealed)
                    it.executeUpdate()
                }
        }
    }

    /**
     * Forgets the credential and archives the source's records, so its items leave the app instead of sitting there
     * never updating. Archived records keep their user fields: connecting again brings them back with their notes.
     */
    fun disconnect(
        user: UUID,
        source: Source,
    ) {
        db.tx { c ->
            c.prepareStatement("DELETE FROM app.connector WHERE user_id = ? AND source = ?").use {
                it.setObject(1, user)
                it.setString(2, source.name)
                it.executeUpdate()
            }
        }
        sync.collectionsOf(user, source.name).forEach { collection ->
            sync.replaceSource(user, collection, source.name, emptyMap(), allowEmpty = true)
        }
        publish(user, ConnectorInfo(source, ConnectorState.NOT_CONNECTED))
    }

    /** Runs one sync now. Never throws; the outcome is stored in the connector row and status record. */
    suspend fun run(
        user: UUID,
        source: Source,
    ) {
        val connector = bySource[source] ?: return
        val sealed = secretOf(user, source) ?: return
        val outcome =
            runCatching {
                val secret = box.open(sealed, aad(user, source))
                writeBack(user, connector, secret)
                val out = connector.sync(secret)
                out.collections.forEach { (collection, records) ->
                    sync.replaceSource(user, collection, source.name, records, allowEmpty = collection in out.mayBeEmpty)
                }
            }
        outcome.exceptionOrNull()?.let { if (it is kotlin.coroutines.cancellation.CancellationException) throw it }
        record(user, connector, outcome.exceptionOrNull())
    }

    /** Forwards user edits (e.g. "watched") to the source, then clears them so the source's answer counts again. */
    private suspend fun writeBack(
        user: UUID,
        connector: Connector,
        secret: String,
    ) {
        for ((collection, fields) in connector.writeBack) {
            val edited = sync.withUserFields(user, collection, connector.source.name, fields)
            if (edited.isEmpty()) continue
            val done = connector.writeBack(secret, edited)
            sync.clearUserFields(user, edited.filter { it.id in done }, fields)
        }
    }

    /**
     * Signed stream URLs for the player. A dead session also flips the connector to `NEEDS_REAUTH`, so the app
     * asks for a new login.
     */
    @Suppress("ThrowsCount")
    suspend fun tumLiveWatch(
        user: UUID,
        slug: String,
        streamId: Long,
    ): Watch {
        val connector = bySource[Source.TUMLIVE] as? TumLiveConnector ?: throw BadRequest("TUM Live is not enabled")
        val result =
            runCatching {
                val sealed = secretOf(user, Source.TUMLIVE) ?: throw NeedsReauth("TUM Live is not connected")
                connector.watch(box.open(sealed, aad(user, Source.TUMLIVE)), slug, streamId)
            }
        val error = result.exceptionOrNull() ?: return result.getOrThrow()
        if (error is kotlin.coroutines.cancellation.CancellationException) throw error
        if (error is NeedsReauth && secretOf(user, Source.TUMLIVE) != null) {
            record(user, connector, error)
        } else if (error !is NeedsReauth) {
            log.warn("TUM Live watch failed for {}: {}", user, error.message?.let(::redactUrls))
        }
        val detail = error.message?.let(::redactUrls)
        throw SourceUnavailable(
            if (error is NeedsReauth) detail ?: "TUM Live session ended" else "TUM Live did not answer: $detail",
            reauth = error is NeedsReauth,
            cause = error,
        )
    }

    /** Runs every connector whose `next_run_at` has passed, one at a time. */
    suspend fun runDue() {
        val due =
            db.tx { c ->
                c.prepareStatement(DUE_SQL).use { st ->
                    st.executeQuery().use { rs ->
                        buildList { while (rs.next()) add(rs.getObject(1, UUID::class.java) to rs.getString(2)) }
                    }
                }
            }
        for ((user, name) in due) {
            val source = runCatching { Source.valueOf(name) }.getOrNull() ?: continue
            run(user, source)
        }
    }

    /** Makes rows synced by an older connector version due now, so a server update refreshes existing data. */
    fun scheduleOutdated(): Int =
        db.tx { c ->
            bySource.values.sumOf { connector ->
                c.prepareStatement(OUTDATED_SQL).use {
                    it.setString(1, connector.source.name)
                    it.setInt(2, connector.version)
                    it.executeUpdate()
                }
            }
        }

    fun start(scope: CoroutineScope): Job =
        scope.launch {
            scheduleOutdated().takeIf { it > 0 }?.let { log.info("re-syncing {} connector(s) from older versions", it) }
            while (isActive) {
                runCatching {
                    runDue()
                }.onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it else log.error("scheduler", it) }
                delay(TICK)
            }
        }

    private fun secretOf(
        user: UUID,
        source: Source,
    ): ByteArray? =
        db.tx { c ->
            c.prepareStatement("SELECT secret FROM app.connector WHERE user_id = ? AND source = ?").use { st ->
                st.setObject(1, user)
                st.setString(2, source.name)
                st.executeQuery().use { rs -> if (rs.next()) rs.getBytes(1) else null }
            }
        }

    private fun record(
        user: UUID,
        connector: Connector,
        error: Throwable?,
    ) {
        val source = connector.source
        // Waiting for confirmation is not a failure: no backoff growth, check again soon.
        val failures = if (error == null || error is Pending) 0 else failuresOf(user, source) + 1
        val state = stateFor(error)
        val wait =
            when (state) {
                ConnectorState.OK -> connector.interval
                ConnectorState.PENDING -> PENDING_CHECK
                else -> backoff(failures)
            }
        val nextRun = now() + wait.inWholeMilliseconds
        val message = error?.let { redactUrls(it.message ?: it::class.simpleName ?: "error").take(MAX_ERROR) }
        if (error != null) log.warn("connector {} failed for {}: {}", source, user, message)
        db.tx { c ->
            c
                .prepareStatement(
                    """
                    UPDATE app.connector SET state = ?, failures = ?, next_run_at = ?, last_error = ?,
                        last_success = CASE WHEN ? THEN now() ELSE last_success END,
                        version = CASE WHEN ? THEN ? ELSE version END
                    WHERE user_id = ? AND source = ?
                    """.trimIndent(),
                ).use {
                    it.setString(1, state.name)
                    it.setInt(2, failures)
                    it.setTimestamp(3, Timestamp(nextRun))
                    it.setString(4, message)
                    it.setBoolean(5, error == null)
                    it.setBoolean(6, error == null)
                    it.setInt(7, connector.version)
                    it.setObject(8, user)
                    it.setString(9, source.name)
                    it.executeUpdate()
                }
        }
        list(user).firstOrNull { it.source == source }?.let { publish(user, it) }
    }

    private fun stateFor(error: Throwable?) =
        when (error) {
            null -> ConnectorState.OK
            is Pending -> ConnectorState.PENDING
            is NeedsReauth -> ConnectorState.NEEDS_REAUTH
            else -> ConnectorState.DEGRADED
        }

    private fun failuresOf(
        user: UUID,
        source: Source,
    ): Int =
        db.tx { c ->
            c.prepareStatement("SELECT failures FROM app.connector WHERE user_id = ? AND source = ?").use { st ->
                st.setObject(1, user)
                st.setString(2, source.name)
                st.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
            }
        }

    /** Status goes out through sync too, so offline clients show the last known state. */
    private fun publish(
        user: UUID,
        info: ConnectorInfo,
    ) {
        sync.putSource(
            user,
            Collections.CONNECTOR,
            info.source.name,
            encodeSource(
                ConnectorSource.serializer(),
                ConnectorSource(info.source, info.state, info.lastSuccess, info.lastError, info.courses),
            ),
        )
    }

    private fun aad(
        user: UUID,
        source: Source,
    ) = "$user/${source.name}"

    companion object {
        private const val DUE_SQL = "SELECT user_id, source FROM app.connector WHERE next_run_at <= now() AND state <> 'NEEDS_REAUTH'"
        private const val OUTDATED_SQL =
            "UPDATE app.connector SET next_run_at = now() WHERE source = ? AND version <> ? AND state <> 'NEEDS_REAUTH'"
        private val TICK = 30.seconds
        private val PENDING_CHECK = 2.minutes
        private const val TOKEN_NAME = "TumPlanner"
        private val BASE_BACKOFF = 5.minutes
        private const val MAX_BACKOFF_MIN = 360L
        private const val MAX_SHIFT = 6
        private const val MAX_ERROR = 500

        fun backoff(failures: Int): Duration = min(BASE_BACKOFF.inWholeMinutes shl min(failures - 1, MAX_SHIFT), MAX_BACKOFF_MIN).minutes
    }
}
