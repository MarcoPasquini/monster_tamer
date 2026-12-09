package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.HealPurchaseRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.domain.model.PotionRule
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class HealPurchaseTransactions(
    private val repository: HealPurchaseRepository,
) {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        rule: PotionRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): PurchaseOperation = repository.begin(
        operationId = operationId,
        playerId = playerId,
        ownedMonsterId = ownedMonsterId,
        rule = rule,
        idempotencyKey = idempotencyKey,
        requestFingerprint = requestFingerprint,
        now = now,
    )

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun hasSufficientFunds(operationId: UUID): Boolean = repository.hasSufficientFunds(operationId)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun debit(operationId: UUID, now: Instant): PurchaseOperation = repository.debit(operationId, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun failBeforeDebit(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): PurchaseOperation = repository.failBeforeDebit(operationId, failureCode, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun requireCompensation(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): PurchaseOperation = repository.requireCompensation(operationId, failureCode, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun compensate(operationId: UUID, now: Instant): PurchaseOperation = repository.compensate(operationId, now)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun complete(
        operationId: UUID,
        result: CollectionHealResult,
        now: Instant,
    ): PurchaseOperation = repository.complete(operationId, result, now)
}
