package com.kanz.server

/** Everything that changes between machines. Values come from the environment, see infra/.env.example. */
data class Config(
    val port: Int,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String,
    /** The owner role, used only to run migrations. In Docker the running server never receives it. */
    val dbAdminUser: String?,
    val dbAdminPassword: String?,
    /** Signs access tokens and keys the hashes of codes and tokens. At least 32 characters. */
    val secret: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpUser: String?,
    val smtpPassword: String?,
    val mailFrom: String,
    val signUpOpen: Boolean,
    val demoEmail: String?,
    val demoPassword: String?,
    /** Peers allowed to tell us the real client address (the local Funnel proxy). Empty: trust nobody. */
    val trustedProxies: Set<String>,
    val ratesUrl: String?,
) {
    init { require(secret.length >= 32) { "KANZ_SECRET must have at least 32 characters" } }

    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): Config {
            fun need(key: String) = env[key]?.takeIf { it.isNotBlank() } ?: error("$key is not set")
            fun opt(key: String) = env[key]?.takeIf { it.isNotBlank() }
            return Config(
                port = opt("PORT")?.toInt() ?: 8080,
                dbUrl = need("DB_URL"), dbUser = need("DB_USER"), dbPassword = need("DB_PASSWORD"),
                dbAdminUser = opt("DB_ADMIN_USER"), dbAdminPassword = opt("DB_ADMIN_PASSWORD"),
                secret = need("KANZ_SECRET"),
                smtpHost = opt("SMTP_HOST") ?: "localhost", smtpPort = opt("SMTP_PORT")?.toInt() ?: 1025,
                smtpUser = opt("SMTP_USER"), smtpPassword = opt("SMTP_PASSWORD"),
                mailFrom = opt("MAIL_FROM") ?: "kanz@kanz.test",
                signUpOpen = opt("SIGN_UP_OPEN")?.toBooleanStrict() ?: false,
                demoEmail = opt("DEMO_EMAIL"), demoPassword = opt("DEMO_PASSWORD"),
                trustedProxies = opt("TRUSTED_PROXIES")?.split(',')?.map { it.trim() }?.toSet().orEmpty(),
                ratesUrl = opt("RATES_URL"),
            )
        }
    }
}
