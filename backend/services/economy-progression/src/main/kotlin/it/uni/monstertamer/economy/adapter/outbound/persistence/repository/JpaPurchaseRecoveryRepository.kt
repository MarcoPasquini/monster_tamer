package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.application.port.outbound.PurchaseRecoveryRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseRecoveryRetry
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchase
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchaseType
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.transaction.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaPurchaseRecoveryRepository(
    private val entityManager: EntityManager,
) : PurchaseRecoveryRepository {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun claimNext(
        type: RecoverablePurchaseType,
        now: Instant,
        leaseUntil: Instant,
    ): RecoverablePurchase? {
        val table = table(type)
        val tierSelect = if (type == RecoverablePurchaseType.HEAL) "potion_tier" else "NULL"
        val countSelect = if (type == RecoverablePurchaseType.UPGRADE) "successful_upgrades_before_purchase" else "NULL"
        val row = entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, idempotency_key,
                       $tierSelect, $countSelect, recovery_attempts
                FROM economy_progression.$table
                WHERE status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED')
                  AND next_attempt_at IS NOT NULL
                  AND next_attempt_at <= :now
                  AND (lease_until IS NULL OR lease_until <= :now)
                ORDER BY next_attempt_at, id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            """.trimIndent(),
        )
            .setParameter("now", now.atOffset(ZoneOffset.UTC))
            .resultList
            .firstOrNull() as? Array<*> ?: return null

        val operationId = row[0] as UUID
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.$table
                SET lease_until = :leaseUntil, updated_at = :now
                WHERE id = :operationId
            """.trimIndent(),
        )
            .setParameter("leaseUntil", leaseUntil.atOffset(ZoneOffset.UTC))
            .setParameter("now", now.atOffset(ZoneOffset.UTC))
            .setParameter("operationId", operationId)
            .executeUpdate()

        return RecoverablePurchase(
            id = operationId,
            playerId = row[1] as UUID,
            ownedMonsterId = row[2] as UUID,
            type = type,
            idempotencyKey = row[3] as String,
            potionTier = row[4]?.let { RecoverablePurchase.PotionTierSnapshot.valueOf(it as String) },
            expectedSuccessfulUpgradeCount = (row[5] as? Number)?.toInt(),
            recoveryAttempts = (row[6] as Number).toInt(),
        )
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun scheduleRetry(retry: PurchaseRecoveryRetry) {
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.${table(retry.type)}
                SET recovery_attempts = :attemptCount,
                    next_attempt_at = :nextAttemptAt,
                    lease_until = NULL,
                    last_error = :lastError,
                    updated_at = :recordedAt
                WHERE id = :operationId
            """.trimIndent(),
        )
            .setParameter("attemptCount", retry.attemptCount)
            .setParameter("nextAttemptAt", retry.nextAttemptAt?.atOffset(ZoneOffset.UTC))
            .setParameter("lastError", retry.lastError)
            .setParameter("recordedAt", retry.recordedAt.atOffset(ZoneOffset.UTC))
            .setParameter("operationId", retry.operationId)
            .executeUpdate()
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun clearRecovery(operationId: UUID, type: RecoverablePurchaseType) {
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.${table(type)}
                SET next_attempt_at = NULL,
                    lease_until = NULL,
                    last_error = NULL
                WHERE id = :operationId
            """.trimIndent(),
        )
            .setParameter("operationId", operationId)
            .executeUpdate()
    }

    private fun table(type: RecoverablePurchaseType): String = when (type) {
        RecoverablePurchaseType.HEAL -> "purchase_operations"
        RecoverablePurchaseType.UPGRADE -> "upgrade_purchase_operations"
    }
}
