package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.UsernameAlreadyExistsException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.PasswordHasher
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.AccountStatus
import it.uni.monstertamer.iam.domain.model.Username
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class RegisterAccountUseCaseTest {
    private val now = Instant.parse("2026-01-02T03:04:05Z")
    private val accounts = mutableMapOf<String, Account>()
    private val repository = object : AccountRepository {
        override fun findByUsername(username: Username): Account? = accounts[username.value]
        override fun findById(id: UUID): Account? = accounts.values.firstOrNull { it.id == id }
        override fun findActiveById(id: UUID): Account? =
            accounts.values.firstOrNull { it.id == id && it.status == AccountStatus.ACTIVE }
        override fun findActiveByIds(ids: Collection<UUID>): List<Account> =
            accounts.values.filter { it.id in ids && it.status == AccountStatus.ACTIVE }
        override fun searchActiveByUsername(
            normalizedQuery: String,
            excludeAccountId: UUID?,
            limit: Int,
        ): List<Account> = accounts.values
            .filter {
                it.status == AccountStatus.ACTIVE &&
                    it.id != excludeAccountId &&
                    it.username.value.contains(normalizedQuery)
            }
            .sortedBy { it.username.value }
            .take(limit)
        override fun countActiveByUsername(normalizedQuery: String, excludeAccountId: UUID?): Long =
            accounts.values.count {
                it.status == AccountStatus.ACTIVE &&
                    it.id != excludeAccountId &&
                    it.username.value.contains(normalizedQuery)
            }.toLong()
        override fun save(account: Account) {
            if (accounts.putIfAbsent(account.username.value, account) != null) {
                throw UsernameAlreadyExistsException()
            }
        }
    }
    private val hasher = object : PasswordHasher {
        var calls = 0
        override fun hash(password: String): String {
            calls++
            return "hash:$password"
        }
        override fun matches(password: String, hash: String): Boolean = hash == "hash:$password"
        override fun dummyMatches(password: String) = Unit
    }
    private val useCase = RegisterAccountUseCase(repository, hasher, object : TimeProvider {
        override fun now(): Instant = now
    })

    @Test
    fun `creates an active account with a hashed password`() {
        val result = useCase.execute(" New.Player ", "correct-horse")
        val saved = accounts.getValue("new.player")
        assertEquals("new.player", result.username)
        assertEquals(AccountStatus.ACTIVE, saved.status)
        assertEquals("hash:correct-horse", saved.passwordHash)
        assertEquals(now, saved.createdAt)
        assertTrue(hasher.calls == 1)
    }

    @Test
    fun `does not hash or save a duplicate normalized username`() {
        useCase.execute("duplicate", "correct-horse")
        val calls = hasher.calls
        assertThrows(UsernameAlreadyExistsException::class.java) {
            useCase.execute(" DUPLICATE ", "another-password")
        }
        assertEquals(calls, hasher.calls)
        assertFalse(accounts.size == 2)
    }
}
