package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseInProgressException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteConflictException
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradePrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.LevelUpgradePricing
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.port.outbound.UpgradePricingState
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseRepository
import it.uni.monstertamer.economy.application.usecase.GetLevelUpgradeQuoteUseCase
import it.uni.monstertamer.economy.application.usecase.PurchaseLevelUpgradeUseCase
import it.uni.monstertamer.economy.application.usecase.UpgradePurchaseTransactions
import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class PurchaseLevelUpgradeUseCaseTest {
    @Test
    fun `price advances per owned monster and completed purchases only`() {
        val playerId = UUID.randomUUID()
        val firstMonster = UUID.randomUUID()
        val secondMonster = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 5_000)
        val collection = FakeCollectionUpgradeGateway()
        val useCase = purchaseUseCase(repository, collection)

        val first = useCase.execute(playerId, firstMonster.toString(), 0, "first")
        val second = useCase.execute(playerId, firstMonster.toString(), 1, "second")
        val other = useCase.execute(playerId, secondMonster.toString(), 0, "other")

        assertEquals(500, first.coinsSpent)
        assertEquals(650, second.coinsSpent)
        assertEquals(500, other.coinsSpent)
        assertEquals(2, repository.successfulUpgrades(playerId, firstMonster))
        assertEquals(1, repository.successfulUpgrades(playerId, secondMonster))
    }

    @Test
    fun `quote reports current collection level and the next per-monster price`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 5_000).apply {
            completePurchases(playerId, monsterId, 1)
        }
        val collection = FakeCollectionUpgradeGateway().apply { levels[monsterId] = 4 }
        val quote = GetLevelUpgradeQuoteUseCase(
            pricing = TestPricing,
            collectionGateway = collection,
            transactions = UpgradePurchaseTransactions(repository),
        ).execute(playerId, monsterId.toString())

        assertEquals(4, quote.currentLevel)
        assertEquals(650, quote.priceCoins)
        assertEquals(1, quote.successfulUpgradeCount)
        assertEquals(0, repository.debitCount)
    }

    @Test
    fun `same idempotency key retries an unknown Collection outcome without a second debit`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 1_000)
        val collection = FakeCollectionUpgradeGateway().apply { failApplyOnce = true }
        val useCase = purchaseUseCase(repository, collection)

        assertThrows(UpgradePurchaseRetryableException::class.java) {
            useCase.execute(playerId, monsterId.toString(), 0, "retry")
        }
        val result = useCase.execute(playerId, monsterId.toString(), 0, "retry")

        assertEquals(500, result.coinsSpent)
        assertEquals(500, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(2, collection.applyCalls)
        assertEquals(collection.idempotencyKeys.first(), collection.idempotencyKeys.last())
        assertEquals(1, repository.successfulUpgrades(playerId, monsterId))
    }

    @Test
    fun `definitive rejection compensates debit without advancing the price`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 500)
        val collection = FakeCollectionUpgradeGateway().apply { rejectionCode = "MONSTER_KNOCKED_DOWN" }
        val useCase = purchaseUseCase(repository, collection)

        val rejected = assertThrows(UpgradePurchaseRejectedException::class.java) {
            useCase.execute(playerId, monsterId.toString(), 0, "rejected")
        }

        assertEquals("MONSTER_KNOCKED_DOWN", rejected.code)
        assertEquals(500, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(1, repository.reversalCount)
        assertEquals(0, repository.successfulUpgrades(playerId, monsterId))
    }

    @Test
    fun `stale quote is rejected before debit`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 1_000)
        val collection = FakeCollectionUpgradeGateway()
        val useCase = purchaseUseCase(repository, collection)
        useCase.execute(playerId, monsterId.toString(), 0, "first")

        assertThrows(UpgradeQuoteConflictException::class.java) {
            useCase.execute(playerId, monsterId.toString(), 0, "stale")
        }
        assertEquals(1, repository.debitCount)
    }

    @Test
    fun `insufficient funds fails before contacting Collection`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 499)
        val collection = FakeCollectionUpgradeGateway()

        val rejected = assertThrows(UpgradePurchaseRejectedException::class.java) {
            purchaseUseCase(repository, collection).execute(playerId, monsterId.toString(), 0, "poor")
        }

        assertEquals("INSUFFICIENT_FUNDS", rejected.code)
        assertEquals(0, collection.prevalidateCalls)
        assertEquals(0, collection.applyCalls)
        assertEquals(499, repository.balance)
    }

    @Test
    fun `ownership violation during upgrade prevalidation fails before debit and releases active lock`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 1_000)
        val collection = FakeCollectionUpgradeGateway().apply {
            prevalidateRejection = CollectionPurchaseRejectedException(403, "OWNERSHIP_VIOLATION")
        }

        val quoteException = assertThrows(UpgradePurchaseRejectedException::class.java) {
            GetLevelUpgradeQuoteUseCase(TestPricing, collection, UpgradePurchaseTransactions(repository))
                .execute(playerId, monsterId.toString())
        }
        assertEquals("OWNERSHIP_VIOLATION", quoteException.code)

        val purchaseException = assertThrows(UpgradePurchaseRejectedException::class.java) {
            purchaseUseCase(repository, collection)
                .execute(playerId, monsterId.toString(), 0, "upgrade-ownership")
        }
        assertEquals("OWNERSHIP_VIOLATION", purchaseException.code)
        assertEquals(0, repository.debitCount)
        assertEquals(1_000, repository.balance)
        assertEquals(false, repository.pricingState(playerId, monsterId).purchaseInProgress)
    }

    @Test
    fun `service auth 401 after debit keeps upgrade debited without compensating`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeUpgradePurchaseRepository(balance = 1_000)
        val collection = FakeCollectionUpgradeGateway().apply {
            applyRejection = CollectionPurchaseRejectedException(401, "UNAUTHORIZED")
        }

        assertThrows(UpgradePurchaseRetryableException::class.java) {
            purchaseUseCase(repository, collection)
                .execute(playerId, monsterId.toString(), 0, "upgrade-auth-retry")
        }

        assertEquals(500, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(0, repository.reversalCount)
        assertEquals(true, repository.pricingState(playerId, monsterId).purchaseInProgress)
    }

    private fun purchaseUseCase(
        repository: FakeUpgradePurchaseRepository,
        collection: FakeCollectionUpgradeGateway,
    ): PurchaseLevelUpgradeUseCase = PurchaseLevelUpgradeUseCase(
        pricing = TestPricing,
        collectionGateway = collection,
        transactions = UpgradePurchaseTransactions(repository),
        gameTimeProvider = object : GameTimeProvider {
            override fun now(): Instant = Instant.parse("2026-12-10T00:00:00Z")

            override fun gameDateAt(instant: Instant): LocalDate = LocalDate.of(2026, 12, 10)
        },
    )

    private object TestPricing : LevelUpgradePricing {
        override fun rule() = LevelUpgradePricingRule(500, 150, "test-v1")
    }

    private class FakeCollectionUpgradeGateway : CollectionUpgradeGateway {
        val levels = mutableMapOf<UUID, Int>()
        val idempotencyKeys = mutableListOf<String>()
        var prevalidateCalls = 0
        var applyCalls = 0
        var failApplyOnce = false
        var rejectionCode: String? = null
        var prevalidateRejection: CollectionPurchaseRejectedException? = null
        var applyRejection: CollectionPurchaseRejectedException? = null

        override fun prevalidateUpgrade(
            playerId: UUID,
            ownedMonsterId: UUID,
        ): CollectionUpgradePrevalidation {
            prevalidateCalls += 1
            prevalidateRejection?.let { throw it }
            return CollectionUpgradePrevalidation(
                eligible = true,
                currentLevel = levels.getOrPut(ownedMonsterId) { 1 },
                rejectionCode = null,
            )
        }

        override fun applyUpgrade(
            playerId: UUID,
            ownedMonsterId: UUID,
            expectedLevel: Int,
            idempotencyKey: String,
        ): CollectionUpgradeResult {
            applyCalls += 1
            idempotencyKeys += idempotencyKey
            if (failApplyOnce) {
                failApplyOnce = false
                throw CollectionUnavailableException()
            }
            applyRejection?.let { throw it }
            rejectionCode?.let { throw CollectionPurchaseRejectedException(422, it) }
            val newLevel = Math.addExact(expectedLevel, 1)
            levels[ownedMonsterId] = newLevel
            return CollectionUpgradeResult(UUID.randomUUID(), newLevel)
        }
    }

    private class FakeUpgradePurchaseRepository(
        var balance: Long,
    ) : UpgradePurchaseRepository {
        var debitCount = 0
        var reversalCount = 0
        private val counts = mutableMapOf<Pair<UUID, UUID>, Int>()
        private val operations = mutableMapOf<Pair<UUID, String>, UpgradePurchaseOperation>()

        override fun pricingState(playerId: UUID, ownedMonsterId: UUID): UpgradePricingState {
            val count = successfulUpgrades(playerId, ownedMonsterId)
            val inProgress = operations.values.any {
                it.playerId == playerId && it.ownedMonsterId == ownedMonsterId &&
                    it.status in setOf(
                        PurchaseOperationStatus.PENDING,
                        PurchaseOperationStatus.DEBITED,
                        PurchaseOperationStatus.COMPENSATION_REQUIRED,
                    )
            }
            return UpgradePricingState(count, inProgress)
        }

        override fun begin(
            operationId: UUID,
            playerId: UUID,
            ownedMonsterId: UUID,
            expectedSuccessfulUpgrades: Int,
            rule: LevelUpgradePricingRule,
            idempotencyKey: String,
            requestFingerprint: String,
            now: Instant,
        ): UpgradePurchaseOperation {
            val key = playerId to idempotencyKey
            operations[key]?.let {
                if (it.requestFingerprint != requestFingerprint) {
                    throw IdempotencyKeyReusedException()
                }
                return it
            }
            if (successfulUpgrades(playerId, ownedMonsterId) != expectedSuccessfulUpgrades) {
                throw UpgradeQuoteConflictException("UPGRADE_QUOTE_EXPIRED")
            }
            if (pricingState(playerId, ownedMonsterId).purchaseInProgress) {
                throw UpgradePurchaseInProgressException()
            }
            return UpgradePurchaseOperation(
                id = operationId,
                playerId = playerId,
                ownedMonsterId = ownedMonsterId,
                successfulUpgradesBeforePurchase = expectedSuccessfulUpgrades,
                priceCoins = rule.priceAfter(expectedSuccessfulUpgrades),
                pricingRuleVersion = rule.version,
                idempotencyKey = idempotencyKey,
                requestFingerprint = requestFingerprint,
                status = PurchaseOperationStatus.PENDING,
                failureCode = null,
                responseBalanceCoins = null,
                collectionOperationId = null,
                expectedLevel = null,
                newLevel = null,
            ).also { operations[key] = it }
        }

        override fun hasSufficientFunds(operationId: UUID): Boolean =
            balance >= find(operationId).priceCoins

        override fun debit(operationId: UUID, expectedLevel: Int, now: Instant): UpgradePurchaseOperation =
            update(operationId) {
                if (it.status != PurchaseOperationStatus.PENDING) {
                    it
                } else if (balance < it.priceCoins) {
                    it.copy(
                        expectedLevel = expectedLevel,
                        status = PurchaseOperationStatus.FAILED,
                        failureCode = "INSUFFICIENT_FUNDS",
                    )
                } else {
                    balance -= it.priceCoins
                    debitCount += 1
                    it.copy(
                        expectedLevel = expectedLevel,
                        status = PurchaseOperationStatus.DEBITED,
                        responseBalanceCoins = balance,
                    )
                }
            }

        override fun failBeforeDebit(
            operationId: UUID,
            failureCode: String,
            now: Instant,
        ): UpgradePurchaseOperation = update(operationId) {
            if (it.status == PurchaseOperationStatus.PENDING) {
                it.copy(status = PurchaseOperationStatus.FAILED, failureCode = failureCode)
            } else {
                it
            }
        }

        override fun requireCompensation(
            operationId: UUID,
            failureCode: String,
            now: Instant,
        ): UpgradePurchaseOperation = update(operationId) {
            if (it.status == PurchaseOperationStatus.DEBITED) {
                it.copy(status = PurchaseOperationStatus.COMPENSATION_REQUIRED, failureCode = failureCode)
            } else {
                it
            }
        }

        override fun compensate(operationId: UUID, now: Instant): UpgradePurchaseOperation =
            update(operationId) {
                if (it.status == PurchaseOperationStatus.COMPENSATION_REQUIRED) {
                    balance += it.priceCoins
                    reversalCount += 1
                    it.copy(status = PurchaseOperationStatus.COMPENSATED, responseBalanceCoins = balance)
                } else {
                    it
                }
            }

        override fun complete(
            operationId: UUID,
            result: CollectionUpgradeResult,
            now: Instant,
        ): UpgradePurchaseOperation = update(operationId) {
            if (it.status == PurchaseOperationStatus.DEBITED) {
                counts[it.playerId to it.ownedMonsterId] = Math.addExact(it.successfulUpgradesBeforePurchase, 1)
                it.copy(
                    status = PurchaseOperationStatus.COMPLETED,
                    collectionOperationId = result.collectionOperationId,
                    newLevel = result.newLevel,
                )
            } else {
                it
            }
        }

        fun successfulUpgrades(playerId: UUID, ownedMonsterId: UUID): Int =
            counts[playerId to ownedMonsterId] ?: 0

        fun completePurchases(playerId: UUID, ownedMonsterId: UUID, count: Int) {
            counts[playerId to ownedMonsterId] = count
        }

        private fun find(operationId: UUID): UpgradePurchaseOperation =
            operations.values.first { it.id == operationId }

        private fun update(
            operationId: UUID,
            transform: (UpgradePurchaseOperation) -> UpgradePurchaseOperation,
        ): UpgradePurchaseOperation {
            val entry = operations.entries.first { it.value.id == operationId }
            return transform(entry.value).also { operations[entry.key] = it }
        }

    }
}
