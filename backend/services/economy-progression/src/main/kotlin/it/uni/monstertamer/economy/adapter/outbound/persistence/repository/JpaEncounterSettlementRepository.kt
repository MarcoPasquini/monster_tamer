package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.economy.adapter.outbound.messaging.EncounterSettlementContractMapper
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.EconomyOutboxEventJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.EconomyOutboxStatus
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.EncounterSettlementJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.SettlementProcessedEventJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletJpaEntity
import it.uni.monstertamer.economy.application.exception.SettlementConflictException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.port.outbound.SettlementOutboxEvent
import it.uni.monstertamer.economy.application.port.outbound.SettlementRetry
import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import jakarta.transaction.Transactional
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class JpaEncounterSettlementRepository(
    private val entityManager: EntityManager,
    private val contractMapper: EncounterSettlementContractMapper,
    private val objectMapper: ObjectMapper,
) : EncounterSettlementRepository {
    override fun intake(
        command: EncounterCompletedCommand,
        requestFingerprint: String,
        rewardRule: EncounterRewardRule,
        now: Instant,
    ) {
        if (entityManager.find(SettlementProcessedEventJpaEntity::class.java, command.eventId) != null) {
            return
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:encounterId))")
            .setParameter("encounterId", command.encounterId.toString())
            .resultList
        if (entityManager.find(SettlementProcessedEventJpaEntity::class.java, command.eventId) != null) {
            return
        }
        val existing = findByEncounterId(command.encounterId, LockModeType.PESSIMISTIC_WRITE)
        if (existing != null) {
            if (existing.requestFingerprint != requestFingerprint) {
                throw SettlementConflictException(command.encounterId.toString())
            }
            entityManager.persist(processedEvent(existing.id, command.eventId, now))
            entityManager.flush()
            return
        }

        WalletPersistenceSupport.createAndLockWallet(entityManager, command.playerId, now)
        val settlement = EncounterSettlementJpaEntity().apply {
            id = UUID.randomUUID()
            encounterId = command.encounterId
            playerId = command.playerId
            completionEventId = command.eventId
            this.requestFingerprint = requestFingerprint
            status = SettlementStatus.PENDING
            eventPayloadJson = contractMapper.encodeCommand(command)
            encounterCompletedAt = command.completedAt
            correlationId = command.correlationId
            causationId = command.causationId
            rewardCoinsPerMaxHp = rewardRule.coinsPerOpponentMaxHp
            rewardThresholdIncrementPercent = rewardRule.thresholdIncrementPercent
            rewardDuplicateBonusPercent = rewardRule.duplicateBonusPercent
            rewardRuleVersion = rewardRule.version
            recoveryAttempts = 0
            nextAttemptAt = now
            createdAt = now
            updatedAt = now
        }
        entityManager.persist(settlement)
        entityManager.persist(processedEvent(settlement.id, command.eventId, now))
        entityManager.flush()
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun claimNext(now: Instant, leaseUntil: Instant): EncounterSettlement? {
        val entity = entityManager.createNativeQuery(
            """
                SELECT * FROM economy_progression.encounter_settlements
                WHERE status IN ('PENDING', 'COLLECTION_APPLIED')
                  AND next_attempt_at IS NOT NULL
                  AND next_attempt_at <= :now
                  AND (lease_until IS NULL OR lease_until <= :now)
                ORDER BY next_attempt_at, id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            """.trimIndent(),
            EncounterSettlementJpaEntity::class.java,
        )
            .setParameter("now", now)
            .resultList
            .firstOrNull() as? EncounterSettlementJpaEntity ?: return null
        entity.leaseUntil = leaseUntil
        entity.updatedAt = now
        entityManager.flush()
        return toDomain(entity)
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun recordCollectionApplied(
        settlementId: UUID,
        consequence: CollectionConsequenceResult,
        baseRewardCoins: Long,
        duplicateBonusCoins: Long,
        now: Instant,
    ): EncounterSettlement {
        val entity = lockedSettlement(settlementId)
        if (entity.status == SettlementStatus.PENDING) {
            entity.status = SettlementStatus.COLLECTION_APPLIED
            entity.collectionOperationId = consequence.operationId
            entity.consequencePayloadJson = consequence.rawPayloadJson
            entity.baseRewardCoins = baseRewardCoins
            entity.duplicateBonusCoins = duplicateBonusCoins
            entity.nextAttemptAt = now
            entity.leaseUntil = null
            entity.lastError = null
            entity.updatedAt = now
            entityManager.flush()
        }
        return toDomain(entity)
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun complete(settlement: EncounterSettlement, now: Instant): EncounterSettlement {
        val entity = lockedSettlement(settlement.id)
        if (entity.status == SettlementStatus.COMPLETED) {
            return toDomain(entity)
        }
        check(entity.status == SettlementStatus.COLLECTION_APPLIED) {
            "Settlement ${settlement.id} cannot complete from ${entity.status}"
        }
        val wallet = WalletPersistenceSupport.createAndLockWallet(entityManager, entity.playerId, now)
        val totalReward = Math.addExact(
            requireNotNull(entity.baseRewardCoins),
            requireNotNull(entity.duplicateBonusCoins),
        )
        if (totalReward > 0) {
            val transaction = WalletPersistenceSupport.recordTransaction(
                entityManager = entityManager,
                playerId = entity.playerId,
                transactionType = ENCOUNTER_REWARD_TRANSACTION_TYPE,
                amountCoins = totalReward,
                operationReference = entity.id,
                now = now,
            )
            entity.walletTransactionId = transaction.id
            wallet.balanceCoins = Math.addExact(wallet.balanceCoins, totalReward)
            wallet.version += 1L
            wallet.updatedAt = now
        }

        val domain = toDomain(entity)
        val outbox = contractMapper.settlementCompleted(domain, UUID.randomUUID(), now)
        entity.resultPayloadJson = outbox.payloadJson
        entity.status = SettlementStatus.COMPLETED
        entity.nextAttemptAt = null
        entity.leaseUntil = null
        entity.lastError = null
        entity.updatedAt = now
        entityManager.persist(
            EconomyOutboxEventJpaEntity().apply {
                id = outbox.eventId
                aggregateId = outbox.aggregateId
                eventType = outbox.eventType
                eventVersion = outbox.eventVersion
                correlationId = outbox.correlationId
                causationId = outbox.causationId
                payloadJson = outbox.payloadJson
                status = EconomyOutboxStatus.PENDING
                attemptCount = 0
                nextAttemptAt = now
                createdAt = now
            },
        )
        entityManager.flush()
        return toDomain(entity)
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun markFailed(settlementId: UUID, failureCode: String, now: Instant) {
        val entity = lockedSettlement(settlementId)
        if (entity.status != SettlementStatus.COMPLETED) {
            entity.status = SettlementStatus.FAILED
            entity.failureCode = failureCode
            entity.nextAttemptAt = null
            entity.leaseUntil = null
            entity.lastError = null
            entity.updatedAt = now
            entityManager.flush()
        }
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun scheduleRetry(retry: SettlementRetry) {
        val entity = lockedSettlement(retry.settlementId)
        entity.recoveryAttempts = retry.attemptCount
        entity.nextAttemptAt = retry.nextAttemptAt
        entity.leaseUntil = null
        entity.lastError = retry.lastError
        entity.updatedAt = retry.recordedAt
        entityManager.flush()
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun clearLease(settlementId: UUID) {
        val entity = lockedSettlement(settlementId)
        entity.leaseUntil = null
        entityManager.flush()
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun claimNextOutbox(now: Instant): SettlementOutboxEvent? {
        val entity = entityManager.createNativeQuery(
            """
                SELECT * FROM economy_progression.economy_outbox_events
                WHERE status = 'PENDING' AND next_attempt_at <= :now
                ORDER BY created_at, id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            """.trimIndent(),
            EconomyOutboxEventJpaEntity::class.java,
        )
            .setParameter("now", now)
            .resultList
            .firstOrNull() as? EconomyOutboxEventJpaEntity ?: return null
        return SettlementOutboxEvent(
            id = entity.id,
            aggregateId = entity.aggregateId,
            eventType = entity.eventType,
            eventVersion = entity.eventVersion,
            correlationId = entity.correlationId,
            causationId = entity.causationId,
            payloadJson = entity.payloadJson,
            attemptCount = entity.attemptCount,
            createdAt = entity.createdAt,
        )
    }

    override fun markOutboxPublished(eventId: UUID, publishedAt: Instant) {
        val entity = entityManager.find(EconomyOutboxEventJpaEntity::class.java, eventId) ?: return
        entity.status = EconomyOutboxStatus.PUBLISHED
        entity.publishedAt = publishedAt
        entityManager.flush()
    }

    override fun markOutboxRetryFailure(
        eventId: UUID,
        attemptCount: Int,
        nextAttemptAt: Instant,
        permanentFailure: Boolean,
    ) {
        val entity = entityManager.find(EconomyOutboxEventJpaEntity::class.java, eventId) ?: return
        entity.attemptCount = attemptCount
        entity.nextAttemptAt = nextAttemptAt
        entity.status = if (permanentFailure) EconomyOutboxStatus.FAILED else EconomyOutboxStatus.PENDING
        entityManager.flush()
    }

    override fun countPendingOutbox(): Long = countOutbox(EconomyOutboxStatus.PENDING)

    override fun countFailedOutbox(): Long = countOutbox(EconomyOutboxStatus.FAILED)

    private fun countOutbox(status: EconomyOutboxStatus): Long = entityManager.createQuery(
        "SELECT COUNT(o) FROM EconomyOutboxEventJpaEntity o WHERE o.status = :status",
        Long::class.javaObjectType,
    )
        .setParameter("status", status)
        .singleResult ?: 0L

    private fun toDomain(entity: EncounterSettlementJpaEntity): EncounterSettlement {
        val consequence = entity.consequencePayloadJson?.let { json ->
            CollectionConsequenceResult(
                operationId = requireNotNull(entity.collectionOperationId),
                acquisitionOutcome = AcquisitionOutcome.valueOf(objectMapper.readTree(json).get("acquisitionOutcome").asText()),
                rawPayloadJson = json,
            )
        }
        return EncounterSettlement(
            id = entity.id,
            command = contractMapper.decodeStoredCommand(
                entityJson = entity.eventPayloadJson,
                eventId = entity.completionEventId,
                correlationId = entity.correlationId,
                causationId = entity.causationId,
            ),
            rewardRule = EncounterRewardRule(
                coinsPerOpponentMaxHp = entity.rewardCoinsPerMaxHp,
                thresholdIncrementPercent = entity.rewardThresholdIncrementPercent,
                duplicateBonusPercent = entity.rewardDuplicateBonusPercent,
                version = entity.rewardRuleVersion,
            ),
            status = entity.status,
            baseRewardCoins = entity.baseRewardCoins,
            duplicateBonusCoins = entity.duplicateBonusCoins,
            consequenceResult = consequence,
            recoveryAttempts = entity.recoveryAttempts,
        )
    }

    private fun processedEvent(settlementId: UUID, eventId: UUID, now: Instant) =
        SettlementProcessedEventJpaEntity().apply {
            this.eventId = eventId
            this.settlementId = settlementId
            processedAt = now
        }

    private fun findByEncounterId(encounterId: UUID, lockMode: LockModeType): EncounterSettlementJpaEntity? =
        entityManager.createQuery(
            "SELECT s FROM EncounterSettlementJpaEntity s WHERE s.encounterId = :encounterId",
            EncounterSettlementJpaEntity::class.java,
        )
            .setParameter("encounterId", encounterId)
            .setLockMode(lockMode)
            .resultList
            .firstOrNull()

    private fun lockedSettlement(settlementId: UUID): EncounterSettlementJpaEntity =
        entityManager.find(EncounterSettlementJpaEntity::class.java, settlementId, LockModeType.PESSIMISTIC_WRITE)
            ?: error("Encounter settlement $settlementId does not exist")

    companion object {
        private const val ENCOUNTER_REWARD_TRANSACTION_TYPE = "ENCOUNTER_REWARD"
    }
}
