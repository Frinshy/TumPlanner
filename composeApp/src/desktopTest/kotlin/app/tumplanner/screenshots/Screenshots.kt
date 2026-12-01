package app.tumplanner.screenshots

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.tumplanner.App
import app.tumplanner.data.AppModel
import app.tumplanner.data.Links
import app.tumplanner.shared.client.BlobStore
import app.tumplanner.shared.client.Session
import app.tumplanner.shared.model.ModelJson
import app.tumplanner.shared.sync.ChangesPage
import app.tumplanner.shared.sync.PushRequest
import app.tumplanner.shared.sync.PushResponse
import app.tumplanner.ui.components.LocalShowScrollbars
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import javax.swing.SwingUtilities

/**
 * Renders the README screenshots: the real app UI at phone size, fed with [DemoData] through a fake server, so no
 * account, network or personal data is involved. Run with `./gradlew :composeApp:screenshots`.
 */
fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "docs/screenshots").apply { mkdirs() }
    val records = DemoData().records()
    val model =
        AppModel(
            blobs = demoBlobs(),
            supabaseUrl = SERVER,
            publishableKey = "demo",
            defaultServer = SERVER,
            httpEngine = fakeServer(records),
        )
    for (size in Size.entries) {
        Renderer(model, size.width, size.height, size.density, size.scrollbars).use { r ->
            r.settle { model.tasks.value.isNotEmpty() }
            r.save(File(out, "${size.prefix}today.png"))
            for ((link, name) in listOf(Links.CALENDAR to "calendar", Links.TASKS to "tasks", Links.LECTURES to "lectures")) {
                model.openLink(link)
                r.settle()
                r.save(File(out, "${size.prefix}$name.png"))
            }
        }
    }
    println("Screenshots written to ${out.path}")
    // The model's sync loop never ends on its own.
    kotlin.system.exitProcess(0)
}

internal const val SERVER = "https://tumplanner.example.com"

/** Window sizes in px and their density: a phone (411 x 914 dp) and a desktop or browser window (1440 x 900 dp). */
private enum class Size(
    val width: Int,
    val height: Int,
    val density: Float,
    val prefix: String,
    val scrollbars: Boolean,
) {
    PHONE(720, 1600, 1.75f, "", scrollbars = false),
    DESKTOP(1800, 1125, 1.25f, "desktop-", scrollbars = true),
}

private const val FRAME_MS = 16L
private const val SETTLE_MS = 2_500L
private const val LOAD_TIMEOUT_MS = 20_000L

/**
 * Owns the scene. Every scene call runs on the Swing thread, where Compose's effects resume too; rendering from
 * another thread races with them. The waits between frames happen off that thread, so effects get their turn.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal class Renderer(
    model: AppModel,
    width: Int,
    height: Int,
    density: Float,
    scrollbars: Boolean,
) : AutoCloseable {
    private val scene =
        onUi {
            ImageComposeScene(width, height, Density(density)) {
                CompositionLocalProvider(LocalShowScrollbars provides scrollbars) { App(model) }
            }
        }
    private val start = System.nanoTime()

    private fun frame() = onUi { scene.render(System.nanoTime() - start) }

    /** Renders frames until [ready] holds (or a timeout), then long enough for animations to finish. */
    fun settle(ready: () -> Boolean = { true }) {
        val deadline = System.currentTimeMillis() + LOAD_TIMEOUT_MS
        while (!ready()) {
            check(System.currentTimeMillis() < deadline) { "Demo data did not load" }
            frame()
            Thread.sleep(FRAME_MS)
        }
        val until = System.currentTimeMillis() + SETTLE_MS
        while (System.currentTimeMillis() < until) {
            frame()
            Thread.sleep(FRAME_MS)
        }
    }

    fun save(file: File) {
        val png = frame().encodeToData(EncodedImageFormat.PNG) ?: error("PNG encoding failed")
        file.writeBytes(png.bytes)
        println("  ${file.name}")
    }

    override fun close() = onUi { scene.close() }
}

private fun <T> onUi(block: () -> T): T {
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    return requireNotNull(result).getOrThrow()
}

/** A signed-in demo session and the dark theme; everything else starts empty. */
internal fun demoBlobs(): BlobStore {
    val session =
        Session("demo", "demo", System.currentTimeMillis() + DAY_MS, "00000000-0000-0000-0000-000000000000", "student@example.com")
    return MemoryBlobs(
        mapOf(
            "session.json" to ModelJson.encodeToString(Session.serializer(), session),
            "owner.txt" to session.userId,
            "theme.txt" to "DARK",
        ),
    )
}

private const val DAY_MS = 24L * 60 * 60 * 1000

private class MemoryBlobs(
    initial: Map<String, String>,
) : BlobStore {
    private val blobs = initial.toMutableMap()

    override suspend fun read(name: String): String? = synchronized(blobs) { blobs[name] }

    override suspend fun write(
        name: String,
        value: String?,
    ) {
        synchronized(blobs) { if (value == null) blobs.remove(name) else blobs[name] = value }
    }
}

/**
 * A tiny server: health, pulls and pushes. Pushed edits are kept and come back on the next pull, like the real
 * server's, so changes made while rendering (settings in the review shots) show up and stay.
 */
internal fun fakeServer(records: List<app.tumplanner.shared.sync.SyncRecord>): MockEngine {
    val stored = records.withIndex().associate { (i, r) -> r.key to r.copy(seq = i + 1L) }.toMutableMap()
    var seq = records.size.toLong()
    return MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        when (request.url.encodedPath) {
            "/health" -> respond("ok")
            "/v1/sync/changes" -> {
                val since = request.url.parameters["since"]?.toLongOrNull() ?: 0
                val page =
                    synchronized(stored) { ChangesPage(stored.values.filter { it.seq > since }.sortedBy { it.seq }, seq, hasMore = false) }
                respond(ModelJson.encodeToString(ChangesPage.serializer(), page), headers = json)
            }
            "/v1/sync/push" -> {
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val push = ModelJson.decodeFromString(PushRequest.serializer(), body)
                synchronized(stored) {
                    push.mutations.forEach { m ->
                        val old =
                            stored[m.key] ?: app.tumplanner.shared.sync
                                .SyncRecord(m.collection, m.recordId)
                        stored[m.key] =
                            old.copy(
                                user =
                                    app.tumplanner.shared.sync
                                        .merge(old.user, m.patch),
                                seq = ++seq,
                            )
                    }
                }
                respond(ModelJson.encodeToString(PushResponse.serializer(), PushResponse(push.mutations.map { it.id })), headers = json)
            }
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
}
