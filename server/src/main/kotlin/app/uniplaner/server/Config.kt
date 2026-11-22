package app.uniplaner.server

/** Server settings, read once from the environment (see `.env.example`). */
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
        fun fromEnv(env: Map<String, String> = System.getenv()): Config {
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

        private fun csv(v: String?) =
            v
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        private const val DEFAULT_PORT = 8080
    }
}
