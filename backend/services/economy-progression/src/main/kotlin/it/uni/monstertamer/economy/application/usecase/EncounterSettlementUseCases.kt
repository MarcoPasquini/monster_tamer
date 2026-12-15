package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionSettlementRejectedException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.EncounterRewardRules
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.port.outbound.CollectionSettlementGateway
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.SettlementRetry
import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import it.uni.monstertamer.economy.domain.model.EncounterReward
import it.uni.monstertamer.economy.domain.policy.EncounterRewardPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import org.jboss.logging.Logger
import java.time.Duration
import java.time.Instant

@ApplicationScoped
class IntakeEncounterSettlementUseCase(
    private val settlementRepository: EncounterSettlementRepository,
    private val rewardRules: EncounterRewardRules,
) {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun execute(command: EncounterCompletedCommand, requestFingerprint: String, now: Instant) {
        settlementRepository.intake(command, requestFingerprint, rewardRules.rule(), now)
    }
}

@ApplicationScoped
class AdvanceEncounterSettlementUseCase(
    private val settlementRepository: EncounterSettlementRepository,
    private val collectionGateway: CollectionSettlementGateway,
    private val gameTimeProvider: GameTimeProvider,
) {
    fun advanceNext(lease: Duration, maxAttempts: Int): Boolean {
        require(maxAttempts > 0) { "Settlement maxAttempts must be positive" }
        val now = gameTimeProvider.now()
        val claimed = settlementRepository.claimNext(now, now.plus(lease)) ?: return false
        try {
            when (claimed.status) {
                SettlementStatus.PENDING -> applyCollectionAndComplete(claimed)
                SettlementStatus.COLLECTION_APPLIED -> settlementRepository.complete(claimed, gameTimeProvider.now())
                SettlementStatus.COMPLETED,
                SettlementStatus.FAILED,
                -> settlementRepository.clearLease(claimed.id)
            }
        } catch (exception: CollectionSettlementRejectedException) {
            LOGGER.errorf(
                exception,
                "Encounter settlement permanently rejected by Collection & Team: settlementId=%s encounterId=%s code=%s",
                claimed.id,
                claimed.command.encounterId,
                exception.code,
            )
            settlementRepository.markFailed(claimed.id, exception.code, gameTimeProvider.now())
        } catch (exception: RuntimeException) {
            scheduleRetry(claimed, exception, maxAttempts)
        }
        return true
    }

    private fun applyCollectionAndComplete(settlement: EncounterSettlement) {
        val consequence = collectionGateway.applyConsequences(settlement.command)
        val reward = rewardFor(settlement, consequence.acquisitionOutcome)
        val applied = settlementRepository.recordCollectionApplied(
            settlementId = settlement.id,
            consequence = consequence,
            baseRewardCoins = reward.baseCoins,
            duplicateBonusCoins = reward.duplicateBonusCoins,
            now = gameTimeProvider.now(),
        )
        settlementRepository.complete(applied, gameTimeProvider.now())
    }

    private fun rewardFor(settlement: EncounterSettlement, acquisitionOutcome: AcquisitionOutcome): EncounterReward {
        if (settlement.command.outcome != EncounterOutcome.VICTORY) {
            return EncounterReward.NONE
        }
        return EncounterRewardPolicy.victoryReward(
            opponentMaxHp = settlement.command.opponentSnapshot.maxHp,
            threshold = settlement.command.threshold,
            duplicateBonusEligible = acquisitionOutcome == AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE,
            rule = settlement.rewardRule,
        )
    }

    private fun scheduleRetry(settlement: EncounterSettlement, exception: RuntimeException, maxAttempts: Int) {
        val attempts = settlement.recoveryAttempts + 1
        val exhausted = attempts >= maxAttempts
        val backoffSeconds = (1L shl attempts.coerceAtMost(MAX_BACKOFF_SHIFT))
            .coerceAtMost(MAX_BACKOFF_SECONDS) + Math.floorMod(settlement.id.hashCode(), 2)
        settlementRepository.scheduleRetry(
            SettlementRetry(
                settlementId = settlement.id,
                attemptCount = attempts,
                recordedAt = gameTimeProvider.now(),
                nextAttemptAt = if (exhausted) null else gameTimeProvider.now().plusSeconds(backoffSeconds),
                lastError = exception::class.simpleName ?: "RuntimeException",
            ),
        )
        if (exhausted) {
            LOGGER.errorf(
                exception,
                "Encounter settlement recovery exhausted without assuming remote outcome: settlementId=%s encounterId=%s attempts=%d",
                settlement.id,
                settlement.command.encounterId,
                attempts,
            )
        } else {
            LOGGER.warnf(
                exception,
                "Encounter settlement recovery scheduled: settlementId=%s encounterId=%s attempts=%d backoffSeconds=%d error=%s",
                settlement.id,
                settlement.command.encounterId,
                attempts,
                backoffSeconds,
                exception::class.simpleName ?: "RuntimeException",
            )
        }
    }

    companion object {
        private const val MAX_BACKOFF_SHIFT = 8
        private const val MAX_BACKOFF_SECONDS = 300L
        private val LOGGER = Logger.getLogger(AdvanceEncounterSettlementUseCase::class.java)
    }
}
