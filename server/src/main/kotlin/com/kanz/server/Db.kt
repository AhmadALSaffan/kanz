package com.kanz.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.time.*
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.toKotlinLocalDate
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class Db(config: Config) : AutoCloseable {
    private val source: HikariDataSource
    private val database: Database

    init {
        if (config.dbAdminUser != null) migrate(config.dbUrl, config.dbAdminUser, config.dbAdminPassword, config.dbUser)
        source = HikariDataSource(HikariConfig().apply {
            jdbcUrl = config.dbUrl; username = config.dbUser; password = config.dbPassword
            maximumPoolSize = 10; isAutoCommit = false; transactionIsolation = "TRANSACTION_READ_COMMITTED"
        })
        database = Database.connect(source)
    }

    /** Runs [block] in one database transaction. Any exception rolls everything back. */
    suspend fun <T> tx(block: JdbcTransaction.() -> T): T = withContext(Dispatchers.IO) {
        transaction(database) { maxAttempts = 1; block() }
    }

    override fun close() = source.close()

    companion object {
        fun migrate(url: String, admin: String, password: String?, appRole: String) {
            Flyway.configure().dataSource(url, admin, password).placeholders(mapOf("appRole" to appRole)).load().migrate()
        }
    }
}

fun Instant.db(): OffsetDateTime = atOffset(ZoneOffset.UTC)
fun OffsetDateTime.api() = toInstant().toKotlinInstant()
fun LocalDate.api() = toKotlinLocalDate()
/** Day [day] of this month, or its last day when the month is shorter. */
fun YearMonth.dayOrLast(day: Int): LocalDate = atDay(minOf(day, lengthOfMonth()))
