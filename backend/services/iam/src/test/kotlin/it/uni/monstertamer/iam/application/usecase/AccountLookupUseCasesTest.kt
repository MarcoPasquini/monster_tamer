package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.AccountNotFoundException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.AccountStatus
import it.uni.monstertamer.iam.domain.model.Username
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class AccountLookupUseCasesTest {
    private val now = Instant.parse("2026-04-01T10:00:00Z")
    private val accounts = mutableListOf<Account>()
    private val repository = object : AccountRepository {
        override fun findByUsername(username: Username): Account? =
            accounts.firstOrNull { it.username == username }

        override fun findById(id: UUID): Account? = accounts.firstOrNull { it.id == id }

        override fun findActiveById(id: UUID): Account? =
            accounts.firstOrNull { it.id == id && it.status == AccountStatus.ACTIVE }

        override fun findActiveByIds(ids: Collection<UUID>): List<Account> =
            accounts.filter { it.id in ids && it.status == AccountStatus.ACTIVE }

        override fun searchActiveByUsername(
            normalizedQuery: String,
            excludeAccountId: UUID?,
            limit: Int,
        ): List<Account> = accounts
            .filter {
                it.status == AccountStatus.ACTIVE &&
                    it.id != excludeAccountId &&
                    it.username.value.contains(normalizedQuery)
            }
            .sortedBy { it.username.value }
            .take(limit)

        override fun countActiveByUsername(normalizedQuery: String, excludeAccountId: UUID?): Long =
            accounts.count {
                it.status == AccountStatus.ACTIVE &&
                    it.id != excludeAccountId &&
                    it.username.value.contains(normalizedQuery)
            }.toLong()

        override fun save(account: Account) {
            accounts.add(account)
        }
    }

    @Test
    fun `search returns full totalCount even when capped by limit and excludes disabled accounts`() {
        val excluded = addAccount("scout_zero")
        addAccount("scout_one")
        addAccount("scout_two")
        addAccount("scout_three")
        addAccount("scout_disabled", status = AccountStatus.DISABLED)

        val result = SearchAccountsUseCase(repository).execute("  SCOUT  ", excluded.id, limit = 2)

        assertEquals(2, result.accounts.size)
        assertEquals(3L, result.totalCount)
        assertEquals(listOf("scout_one", "scout_three"), result.accounts.map { it.username })
    }

    @Test
    fun `search validates query length and limit bounds`() {
        val useCase = SearchAccountsUseCase(repository)

        assertThrows(DomainValidationException::class.java) { useCase.execute("a") }
        assertThrows(DomainValidationException::class.java) { useCase.execute("a".repeat(33)) }
        assertThrows(DomainValidationException::class.java) { useCase.execute("scout", limit = 0) }
        assertThrows(DomainValidationException::class.java) { useCase.execute("scout", limit = 51) }
    }

    @Test
    fun `get active account rejects missing or disabled accounts`() {
        val active = addAccount("active_tamer")
        val disabled = addAccount("disabled_tamer", status = AccountStatus.DISABLED)
        val useCase = GetActiveAccountUseCase(repository)

        assertEquals("active_tamer", useCase.execute(active.id).username)
        assertThrows(AccountNotFoundException::class.java) { useCase.execute(disabled.id) }
        assertThrows(AccountNotFoundException::class.java) { useCase.execute(UUID.randomUUID()) }
    }

    @Test
    fun `resolve active accounts deduplicates ids and rejects oversized batches`() {
        val first = addAccount("batch_one")
        val second = addAccount("batch_two")
        val disabled = addAccount("batch_disabled", status = AccountStatus.DISABLED)
        val useCase = ResolveActiveAccountsUseCase(repository)

        val resolved = useCase.execute(listOf(first.id, first.id, second.id, disabled.id, UUID.randomUUID()))
        assertEquals(setOf("batch_one", "batch_two"), resolved.map { it.username }.toSet())

        assertThrows(DomainValidationException::class.java) {
            useCase.execute((1..201).map { UUID.randomUUID() })
        }
    }

    private fun addAccount(username: String, status: AccountStatus = AccountStatus.ACTIVE): Account {
        val account = Account(
            id = UUID.randomUUID(),
            username = Username.parse(username),
            passwordHash = "hash",
            status = status,
            createdAt = now,
            updatedAt = now,
        )
        accounts.add(account)
        return account
    }
}
