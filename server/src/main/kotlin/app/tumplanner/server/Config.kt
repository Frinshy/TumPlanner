package app.tumplanner.server

import java.nio.file.Files
import java.nio.file.Path

/**
 * Server settings, read once from the environment (see `.env.example`).
 * For local runs (IDE, `./gradlew :server:run`) a `.env` in the working directory or a parent fills in
 * whatever the environment does not set. Real environment variables always win.
 */
data class Config(
    val port: Int,
    val databaseUrl: String,
    val databaseUser: String,
    val databasePassword: String,
    val jwksUrl: String,
    val jwtIssuer: String,
    val jwtAudience: String,
    val allowedEmails: Set<String>,
    val allowedOrigins: List<String>,
    val encryptionKey: String,
    val schedulerEnabled: Boolean,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = dotEnv(Path.of("").toAbsolutePath()) + System.getenv()): Config {
            fun req(name: String) = env[name]?.takeIf { it.isNotBlank() } ?: error("Missing env var $name (see .env.example)")
            val supabaseUrl = req("SUPABASE_URL").trimEnd('/')
            return Config(
                port = env["SERVER_PORT"]?.toIntOrNull() ?: DEFAULT_PORT,
                databaseUrl = req("DATABASE_URL"),
                databaseUser = req("DATABASE_USER"),
                databasePassword = req("DATABASE_PASSWORD"),
                jwksUrl = env["SUPABASE_JWKS_URL"]?.takeIf { it.isNotBlank() } ?: "$supabaseUrl/auth/v1/.well-known/jwks.json",
                jwtIssuer = "$supabaseUrl/auth/v1",
                jwtAudience = env["SUPABASE_JWT_AUDIENCE"]?.takeIf { it.isNotBlank() } ?: "authenticated",
                allowedEmails = csv(env["ALLOWED_EMAILS"]).map { it.lowercase() }.toSet(),
                allowedOrigins = csv(env["ALLOWED_ORIGINS"]),
                encryptionKey = req("SECRETS_ENCRYPTION_KEY"),
                schedulerEnabled = env["SCHEDULER_ENABLED"] != "false",
            )
        }

        /** `KEY=value` lines of the nearest `.env` at or above [dir]; comments and other lines are skipped. */
        fun dotEnv(dir: Path): Map<String, String> {
            val file =
                generateSequence(dir) { it.parent }.map { it.resolve(".env") }.firstOrNull { Files.isRegularFile(it) }
                    ?: return emptyMap()
            return parseDotEnv(Files.readString(file))
        }

        fun parseDotEnv(text: String): Map<String, String> =
            text
                .lines()
                .map { it.trim() }
                .filter { !it.startsWith("#") && KEY_LINE.matches(it) }
                .associate { it.substringBefore('=').trim() to unquote(it.substringAfter('=').trim()) }

        private fun unquote(v: String): String {
            val quoted = v.length >= 2 && v.first() in QUOTES && v.last() == v.first()
            return if (quoted) v.substring(1, v.length - 1) else v
        }

        private const val QUOTES = "\"'"
        private val KEY_LINE = Regex("""[A-Za-z_][A-Za-z0-9_]*\s*=.*""")

        private fun csv(v: String?) =
            v
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        private const val DEFAULT_PORT = 8080
    }
}
