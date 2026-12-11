package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseRepository
import it.uni.monstertamer.economy.application.port.outbound.UpgradePricingState
import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class UpgradePurchaseTransactions(
    private val repository: UpgradePurchaseRepository,
) {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun pricingState(playerId: UUID, ownedMonsterId: UUID): UpgradePricingState =
        repository.pricingState(playerId, ownedMonsterId)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedSuccessfulUpgrades: Int,
        rule: LevelUpgradePricingRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): UpgradePurchaseOperation = repository.begin(
        operationId = operationId,
        playerId = playerId,
        ownedMonsterId = ownedMonsterId,
        expectedSuccessfulUpgrades = expectedSuccessfulUpgrades,
        rule = rule,
        idempotencyKey = idempotencyKey,
        requestFingerprint = requestFingerprint,
        now = now,
    )

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun storeExpectedLevel(operationId: UUID, expectedLevel: Int, now: Instant): UpgradePurchaseOperation =
        repository.storeExpectedLevel(operationId, expectedLevel, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun hasSufficientFunds(operationId: UUID): Boolean = repository.hasSufficientFunds(operationId)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun debit(operationId: UUID, now: Instant): UpgradePurchaseOperation = repository.debit(operationId, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun failBeforeDebit(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): UpgradePurchaseOperation = repository.failBeforeDebit(operationId, failureCode, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun requireCompensation(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): UpgradePurchaseOperation = repository.requireCompensation(operationId, failureCode, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun compensate(operationId: UUID, now: Instant): UpgradePurchaseOperation =
        repository.compensate(operationId, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun complete(
        operationId: UUID,
        result: CollectionUpgradeResult,
        now: Instant,
    ): UpgradePurchaseOperation = repository.complete(operationId, result, now)
}
