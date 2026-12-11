package it.uni.monstertamer.legacyiam

import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

class JdbcLegacyAccountStore : LegacyAccountStore {
    private val enabled = System.getenv("LEGACY_IAM_MIGRATION_ENABLED")?.toBooleanStrictOrNull() ?: true
    private val jdbcUrl = System.getenv("LEGACY_IAM_DB_JDBC_URL").orEmpty()
    private val username = System.getenv("LEGACY_IAM_DB_USERNAME").orEmpty()
    private val password = System.getenv("LEGACY_IAM_DB_PASSWORD").orEmpty()

    override fun findById(id: UUID): LegacyIamAccount? = find("id = ?", id)

    override fun findByUsername(username: String): LegacyIamAccount? =
        find("normalized_username = ?", username.trim().lowercase())

    private fun find(predicate: String, value: Any): LegacyIamAccount? {
        if (!enabled || jdbcUrl.isBlank()) {
            return null
        }
        openConnection().use { connection ->
            if (!accountsTableExists(connection)) {
                return null
            }
            connection.prepareStatement(
                """
                SELECT id, normalized_username, password_hash, status
                FROM iam.accounts
                WHERE $predicate
                """.trimIndent(),
            ).use { statement ->
                statement.setObject(1, value)
                statement.executeQuery().use { result ->
                    if (!result.next()) {
                        return null
                    }
                    return LegacyIamAccount(
                        id = result.getObject("id", UUID::class.java),
                        username = result.getString("normalized_username"),
                        passwordHash = result.getString("password_hash"),
                        enabled = result.getString("status") == "ACTIVE",
                    )
                }
            }
        }
    }

    private fun accountsTableExists(connection: Connection): Boolean =
        connection.prepareStatement("SELECT to_regclass('iam.accounts')").use { statement ->
            statement.executeQuery().use { result ->
                result.next() && result.getObject(1) != null
            }
        }

    private fun openConnection(): Connection = DriverManager.getConnection(jdbcUrl, username, password)
}
