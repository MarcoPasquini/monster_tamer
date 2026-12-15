package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRetryableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealPrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionPurchaseGateway
import it.uni.monstertamer.economy.application.port.outbound.HealPurchaseRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.port.outbound.PotionCatalog as PotionCatalogPort
import it.uni.monstertamer.economy.application.usecase.HealOwnedMonsterUseCase
import it.uni.monstertamer.economy.application.usecase.HealPurchaseTransactions
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class HealOwnedMonsterUseCaseTest {
    @Test
    fun `purchase charges the full price when Collection caps a partial heal`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 100)
        val collection = FakeCollectionGateway().apply {
            appliedResult = CollectionHealResult(UUID.randomUUID(), healedAmountHp = 12, currentHp = 100, maxHp = 100)
        }
        val useCase = useCase(repository, collection)

        val result = useCase.execute(playerId, monsterId.toString(), "BASE", "purchase-1")

        assertEquals(100, result.coinsSpent)
        assertEquals(12, result.healedAmountHp)
        assertEquals(100, result.currentHp)
        assertEquals(0, result.walletBalanceCoins)
        assertEquals(1, collection.applyCalls)
        assertEquals(1, collection.prevalidateCalls)
        assertEquals(0, repository.balance)
    }

    @Test
    fun `retry after unknown Collection outcome reuses the debit and operation identity`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 200)
        val collection = FakeCollectionGateway().apply {
            failApplyOnce = true
            appliedResult = CollectionHealResult(UUID.randomUUID(), healedAmountHp = 50, currentHp = 80, maxHp = 100)
        }
        val useCase = useCase(repository, collection)

        assertThrows(HealPurchaseRetryableException::class.java) {
            useCase.execute(playerId, monsterId.toString(), "PRO", "purchase-2")
        }
        val result = useCase.execute(playerId, monsterId.toString(), "PRO", "purchase-2")

        assertEquals(1, repository.debitCount)
        assertEquals(0, repository.balance)
        assertEquals(2, collection.applyCalls)
        assertEquals(1, collection.prevalidateCalls)
        assertEquals(collection.idempotencyKeys.first(), collection.idempotencyKeys.last())
        assertEquals(result.operationId.toString(), collection.idempotencyKeys.last())
    }

    @Test
    fun `definitive Collection rejection after debit refunds exactly once`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 375)
        val collection = FakeCollectionGateway().apply {
            rejectApply = true
        }
        val useCase = useCase(repository, collection)

        val first = assertThrows(HealPurchaseRejectedException::class.java) {
            useCase.execute(playerId, monsterId.toString(), "ULTRA", "purchase-3")
        }
        val repeated = assertThrows(HealPurchaseRejectedException::class.java) {
            useCase.execute(playerId, monsterId.toString(), "ULTRA", "purchase-3")
        }

        assertEquals("MONSTER_ALREADY_FULL_HP", first.code)
        assertEquals(first.code, repeated.code)
        assertEquals(375, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(1, repository.reversalCount)
        assertEquals(1, collection.applyCalls)
    }

    @Test
    fun `Collection service-auth rejection after debit preserves debited state for safe retry`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 200)
        val collection = FakeCollectionGateway().apply {
            rejectApply = true
            rejectionStatus = 403
            rejectionCode = "INSUFFICIENT_SCOPE"
        }

        assertThrows(HealPurchaseRetryableException::class.java) {
            useCase(repository, collection).execute(playerId, monsterId.toString(), "PRO", "purchase-auth")
        }

        assertEquals(0, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(0, repository.reversalCount)
        assertEquals(1, collection.applyCalls)
    }

    @Test
    fun `Collection ownership rejection after debit refunds exactly once`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 200)
        val collection = FakeCollectionGateway().apply {
            rejectApply = true
            rejectionStatus = 403
            rejectionCode = "OWNERSHIP_VIOLATION"
        }

        val exception = assertThrows(HealPurchaseRejectedException::class.java) {
            useCase(repository, collection).execute(playerId, monsterId.toString(), "PRO", "purchase-own")
        }

        assertEquals("OWNERSHIP_VIOLATION", exception.code)
        assertEquals(200, repository.balance)
        assertEquals(1, repository.debitCount)
        assertEquals(1, repository.reversalCount)
        assertEquals(1, collection.applyCalls)
    }

    @Test
    fun `prevalidation returning eligible false preserves rejection code from Collection`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val repository = FakeHealPurchaseRepository(initialBalance = 200)
        val collection = FakeCollectionGateway().apply {
            prevalidateResult = CollectionHealPrevalidation(
                eligible = false,
                currentHp = 100,
                maxHp = 100,
                rejectionCode = "MONSTER_ALREADY_FULL_HP",
            )
        }

        val exception = assertThrows(HealPurchaseRejectedException::class.java) {
            useCase(repository, collection).execute(playerId, monsterId.toString(), "BASE", "purchase-full-hp")
        }

        assertEquals("MONSTER_ALREADY_FULL_HP", exception.code)
        assertEquals(0, repository.debitCount)
        assertEquals(0, collection.applyCalls)
    }

    @Test
    fun `insufficient funds fails before calling Collection`() {
        val repository = FakeHealPurchaseRepository(initialBalance = 99)
        val collection = FakeCollectionGateway()

        val exception = assertThrows(HealPurchaseRejectedException::class.java) {
            useCase(repository, collection).execute(
                UUID.randomUUID(),
                UUID.randomUUID().toString(),
                "BASE",
                "purchase-4",
            )
        }

        assertEquals("INSUFFICIENT_FUNDS", exception.code)
        assertEquals(0, collection.prevalidateCalls)
        assertEquals(0, collection.applyCalls)
        assertEquals(99, repository.balance)
    }

    private fun useCase(
        repository: FakeHealPurchaseRepository,
        collection: FakeCollectionGateway,
    ): HealOwnedMonsterUseCase = HealOwnedMonsterUseCase(
        potionCatalog = object : PotionCatalogPort {
            private val rules = mapOf(
                PotionTier.BASE to PotionRule(PotionTier.BASE, 100, 25, "test-v1"),
                PotionTier.PRO to PotionRule(PotionTier.PRO, 200, 50, "test-v1"),
                PotionTier.ULTRA to PotionRule(PotionTier.ULTRA, 375, 100, "test-v1"),
            )

            override fun ruleFor(tier: PotionTier): PotionRule = rules.getValue(tier)

            override fun allRules(): List<PotionRule> = rules.values.toList()
        },
        collectionGateway = collection,
        transactions = HealPurchaseTransactions(repository),
        gameTimeProvider = object : GameTimeProvider {
            override fun now(): Instant = Instant.parse("2026-12-09T00:00:00Z")

            override fun gameDateAt(instant: Instant): LocalDate = LocalDate.of(2026, 12, 9)
        },
    )

    private class FakeCollectionGateway : CollectionPurchaseGateway {
        var prevalidateCalls = 0
        var applyCalls = 0
        var failApplyOnce = false
        var rejectApply = false
        var rejectionStatus = 422
        var rejectionCode = "MONSTER_ALREADY_FULL_HP"
        var prevalidateResult = CollectionHealPrevalidation(true, currentHp = 50, maxHp = 100)
        var appliedResult = CollectionHealResult(UUID.randomUUID(), 25, 50, 100)
        val idempotencyKeys = mutableListOf<String>()

        override fun prevalidateHeal(
            playerId: UUID,
            ownedMonsterId: UUID,
            healAmountHp: Int,
        ): CollectionHealPrevalidation {
            prevalidateCalls += 1
            return prevalidateResult
        }

        override fun applyHeal(
            playerId: UUID,
            ownedMonsterId: UUID,
            healAmountHp: Int,
            idempotencyKey: String,
        ): CollectionHealResult {
            applyCalls += 1
            idempotencyKeys += idempotencyKey
            if (failApplyOnce) {
                failApplyOnce = false
                throw CollectionUnavailableException()
            }
            if (rejectApply) {
                throw CollectionPurchaseRejectedException(rejectionStatus, rejectionCode)
            }
            return appliedResult
        }
    }

    private class FakeHealPurchaseRepository(
        initialBalance: Long,
    ) : HealPurchaseRepository {
        var balance = initialBalance
        var debitCount = 0
        var reversalCount = 0
        private val operations = mutableMapOf<Pair<UUID, String>, PurchaseOperation>()

        override fun begin(
            operationId: UUID,
            playerId: UUID,
            ownedMonsterId: UUID,
            rule: PotionRule,
            idempotencyKey: String,
            requestFingerprint: String,
            now: Instant,
        ): PurchaseOperation {
            val key = playerId to idempotencyKey
            return operations.getOrPut(key) {
                PurchaseOperation(
                    id = operationId,
                    playerId = playerId,
                    ownedMonsterId = ownedMonsterId,
                    potionTier = rule.tier,
                    priceCoins = rule.priceCoins,
                    healAmountHp = rule.healAmountHp,
                    pricingRuleVersion = rule.version,
                    idempotencyKey = idempotencyKey,
                    requestFingerprint = requestFingerprint,
                    status = PurchaseOperationStatus.PENDING,
                    failureCode = null,
                    responseBalanceCoins = null,
                    collectionOperationId = null,
                    healedAmountHp = null,
                    currentHp = null,
                    maxHp = null,
                )
            }
        }

        override fun debit(operationId: UUID, now: Instant): PurchaseOperation = update(operationId) { operation ->
            if (operation.status != PurchaseOperationStatus.PENDING) {
                operation
            } else if (balance < operation.priceCoins) {
                operation.copy(status = PurchaseOperationStatus.FAILED, failureCode = "INSUFFICIENT_FUNDS")
            } else {
                balance -= operation.priceCoins
                debitCount += 1
                operation.copy(
                    status = PurchaseOperationStatus.DEBITED,
                    responseBalanceCoins = balance,
                )
            }
        }

        override fun hasSufficientFunds(operationId: UUID): Boolean {
            val operation = operations.values.first { it.id == operationId }
            return operation.status != PurchaseOperationStatus.PENDING || balance >= operation.priceCoins
        }

        override fun failBeforeDebit(
            operationId: UUID,
            failureCode: String,
            now: Instant,
        ): PurchaseOperation = update(operationId) { operation ->
            if (operation.status == PurchaseOperationStatus.PENDING) {
                operation.copy(status = PurchaseOperationStatus.FAILED, failureCode = failureCode)
            } else {
                operation
            }
        }

        override fun requireCompensation(
            operationId: UUID,
            failureCode: String,
            now: Instant,
        ): PurchaseOperation = update(operationId) { operation ->
            if (operation.status == PurchaseOperationStatus.DEBITED) {
                operation.copy(
                    status = PurchaseOperationStatus.COMPENSATION_REQUIRED,
                    failureCode = failureCode,
                )
            } else {
                operation
            }
        }

        override fun compensate(operationId: UUID, now: Instant): PurchaseOperation =
            update(operationId) { operation ->
                if (operation.status == PurchaseOperationStatus.COMPENSATION_REQUIRED) {
                    balance += operation.priceCoins
                    reversalCount += 1
                    operation.copy(
                        status = PurchaseOperationStatus.COMPENSATED,
                        responseBalanceCoins = balance,
                    )
                } else {
                    operation
                }
            }

        override fun complete(
            operationId: UUID,
            result: CollectionHealResult,
            now: Instant,
        ): PurchaseOperation = update(operationId) { operation ->
            if (operation.status == PurchaseOperationStatus.DEBITED) {
                operation.copy(
                    status = PurchaseOperationStatus.COMPLETED,
                    collectionOperationId = result.collectionOperationId,
                    healedAmountHp = result.healedAmountHp,
                    currentHp = result.currentHp,
                    maxHp = result.maxHp,
                )
            } else {
                operation
            }
        }

        private fun update(operationId: UUID, transform: (PurchaseOperation) -> PurchaseOperation): PurchaseOperation {
            val entry = operations.entries.firstOrNull { it.value.id == operationId }
                ?: error("Unknown operation $operationId")
            return transform(entry.value).also { operations[entry.key] = it }
        }
    }
}
