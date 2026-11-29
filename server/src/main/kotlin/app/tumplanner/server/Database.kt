package app.tumplanner.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import java.sql.Connection
import javax.sql.DataSource

/** Applies forward-only Flyway migrations from `db/migration` into schema `app`. Runs on startup and in tests. */
fun migrate(dataSource: DataSource) {
    Flyway
        .configure()
        .dataSource(dataSource)
        .schemas("app")
        .defaultSchema("app")
        .load()
        .migrate()
}

/**
 * Supabase: use the session-mode pooler (port 5432) or a direct connection. The transaction-mode pooler
 * (port 6543) breaks prepared statements.
 */
fun dataSource(
    url: String,
    user: String,
    password: String,
): HikariDataSource =
    HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = url
            username = user
            this.password = password
            maximumPoolSize = POOL_SIZE
            isAutoCommit = false
        },
    )

/** Runs [block] in one transaction; commits on success, rolls back on any exception. */
fun <T> DataSource.tx(block: (Connection) -> T): T =
    connection.use { c ->
        c.autoCommit = false
        try {
            block(c).also { c.commit() }
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Throwable,
        ) {
            c.rollback()
            throw e
        }
    }

private const val POOL_SIZE = 5
