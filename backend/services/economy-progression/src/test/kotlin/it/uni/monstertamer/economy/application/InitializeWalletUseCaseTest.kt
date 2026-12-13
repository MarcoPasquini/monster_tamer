package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidWalletInitializationRequestException
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.StoredWalletInitialization
import it.uni.monstertamer.economy.application.port.outbound.WalletInitializationRepository
import it.uni.monstertamer.economy.application.usecase.InitializeWalletUseCase
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class InitializeWalletUseCaseTest {
    private val fixedNow = Instant.parse("2026-04-01T10:00:00Z")
    private val timeProvider = object : GameTimeProvider {
        override fun now(): Instant = fixedNow
        override fun gameDateAt(instant: Instant): LocalDate = LocalDate.of(2026, 4, 1)
    }

    @Test
    fun `initializes wallet once and replays identical request idempotently`() {
        val repository = InMemoryWalletInitializationRepository()
        val useCase = InitializeWalletUseCase(repository, timeProvider)
        val playerId = UUID.randomUUID()
        val key = UUID.randomUUID().toString()

        val first = useCase.execute(playerId.toString(), key)
        val replay = useCase.execute(playerId.toString(), key)

        assertEquals(playerId, first.playerId)
        assertEquals(0L, first.balanceCoins)
        assertEquals(first, replay)
        assertEquals(1, repository.ensureCalls)
    }

    @Test
    fun `rejects idempotency key reuse with a different player id`() {
        val repository = InMemoryWalletInitializationRepository()
        val useCase = InitializeWalletUseCase(repository, timeProvider)
        val key = UUID.randomUUID().toString()

        useCase.execute(UUID.randomUUID().toString(), key)

        assertThrows(IdempotencyKeyReusedException::class.java) {
            useCase.execute(UUID.randomUUID().toString(), key)
        }
    }

    @Test
    fun `validates idempotency key and canonical player uuid`() {
        val useCase = InitializeWalletUseCase(InMemoryWalletInitializationRepository(), timeProvider)

        assertThrows(InvalidIdempotencyKeyException::class.java) {
            useCase.execute(UUID.randomUUID().toString(), " ")
        }
        assertThrows(InvalidWalletInitializationRequestException::class.java) {
            useCase.execute("not-a-uuid", UUID.randomUUID().toString())
        }
    }

    private class InMemoryWalletInitializationRepository : WalletInitializationRepository {
        private val byKey = linkedMapOf<String, StoredWalletInitialization>()
        var ensureCalls: Int = 0

        override fun findByIdempotencyKey(idempotencyKey: String): StoredWalletInitialization? = byKey[idempotencyKey]

        override fun ensureWalletAndRecordOperation(
            operationId: UUID,
            playerId: UUID,
            idempotencyKey: String,
            requestFingerprint: String,
            now: Instant,
        ): StoredWalletInitialization? {
            ensureCalls += 1
            if (byKey.containsKey(idempotencyKey)) {
                return null
            }
            val stored = StoredWalletInitialization(
                operationId = operationId,
                playerId = playerId,
                idempotencyKey = idempotencyKey,
                requestFingerprint = requestFingerprint,
                walletBalanceCoins = 0L,
                createdAt = now,
            )
            byKey[idempotencyKey] = stored
            return stored
        }
    }
}
