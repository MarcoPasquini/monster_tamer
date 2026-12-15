package it.uni.monstertamer.economy.application.port.outbound

import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import java.time.Instant
import java.util.UUID

enum class EncounterOutcome {
    VICTORY,
    DEFEAT,
    FLIGHT,
}

enum class AcquisitionOutcome {
    NONE,
    ACQUIRED,
    UPGRADED,
    DUPLICATE_BONUS_ELIGIBLE,
}

enum class SettlementStatus {
    PENDING,
    COLLECTION_APPLIED,
    COMPLETED,
    FAILED,
}

data class BattleMonsterOutcome(
    val ownedMonsterId: UUID,
    val remainingHp: Int,
)

data class DefeatedOpponent(
    val speciesId: UUID,
    val level: Int,
)

data class AbilitySnapshot(
    val id: UUID,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class TeamMemberSnapshot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
)

data class OpponentSnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
)

data class EncounterCompletedCommand(
    val eventId: UUID,
    val encounterId: UUID,
    val playerId: UUID,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val teamMonsters: List<BattleMonsterOutcome>,
    val knockedOutOrder: List<UUID> = emptyList(),
    val flightPenaltyMonsterId: UUID?,
    val defeatedOpponent: DefeatedOpponent?,
    val teamSnapshot: List<TeamMemberSnapshot>,
    val opponentSnapshot: OpponentSnapshot,
    val correlationId: String,
    val causationId: String?,
)

data class CollectionConsequenceResult(
    val operationId: UUID,
    val acquisitionOutcome: AcquisitionOutcome,
    val rawPayloadJson: String,
)

data class SettledMonsterSummary(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
)

data class LostMonsterSummary(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class SettlementConsequenceSummary(
    val acquisitionOutcome: AcquisitionOutcome,
    val acquiredMonster: SettledMonsterSummary?,
    val upgradedMonster: SettledMonsterSummary?,
    val duplicateSpeciesId: UUID?,
    val lostMonsterIds: List<UUID>,
    val lostMonsters: List<LostMonsterSummary>,
    val knockedDownMonsters: List<SettledMonsterSummary>,
)

data class SettlementRewardSummary(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val totalCoins: Long,
    val walletTransactionId: UUID? = null,
)

data class EncounterSettlementView(
    val settlementId: UUID,
    val encounterId: UUID,
    val playerId: UUID,
    val status: SettlementStatus,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: SettlementRewardSummary?,
    val consequences: SettlementConsequenceSummary?,
)

data class EncounterSettlement(
    val id: UUID,
    val command: EncounterCompletedCommand,
    val rewardRule: EncounterRewardRule,
    val status: SettlementStatus,
    val baseRewardCoins: Long?,
    val duplicateBonusCoins: Long?,
    val walletTransactionId: UUID? = null,
    val consequenceResult: CollectionConsequenceResult?,
    val recoveryAttempts: Int,
)

data class SettlementRetry(
    val settlementId: UUID,
    val attemptCount: Int,
    val recordedAt: Instant,
    val nextAttemptAt: Instant?,
    val lastError: String,
)

interface CollectionSettlementGateway {
    fun applyConsequences(command: EncounterCompletedCommand): CollectionConsequenceResult
}

interface EncounterRewardRules {
    fun rule(): EncounterRewardRule
}

data class SettlementOutboxEvent(
    val id: UUID,
    val aggregateId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val correlationId: String?,
    val causationId: String?,
    val payloadJson: String,
    val attemptCount: Int,
    val createdAt: Instant,
)

interface SettlementEventPublisher {
    fun publish(event: SettlementOutboxEvent)
}

interface EncounterSettlementRepository {
    fun intake(command: EncounterCompletedCommand, requestFingerprint: String, rewardRule: EncounterRewardRule, now: Instant)

    fun findByEncounterId(encounterId: UUID): EncounterSettlementView?

    fun claimNext(now: Instant, leaseUntil: Instant): EncounterSettlement?

    fun recordCollectionApplied(
        settlementId: UUID,
        consequence: CollectionConsequenceResult,
        baseRewardCoins: Long,
        duplicateBonusCoins: Long,
        now: Instant,
    ): EncounterSettlement

    fun complete(settlement: EncounterSettlement, now: Instant): EncounterSettlement

    fun markFailed(settlementId: UUID, failureCode: String, now: Instant)

    fun scheduleRetry(retry: SettlementRetry)

    fun clearLease(settlementId: UUID)

    fun claimNextOutbox(now: Instant): SettlementOutboxEvent?

    fun markOutboxPublished(eventId: UUID, publishedAt: Instant)

    fun markOutboxRetryFailure(eventId: UUID, attemptCount: Int, nextAttemptAt: Instant, permanentFailure: Boolean)

    fun countPendingOutbox(): Long

    fun countFailedOutbox(): Long
}
