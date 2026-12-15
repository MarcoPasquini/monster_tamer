package it.uni.monstertamer.encounter.application.port.outbound

import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.OutboxStatus
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import it.uni.monstertamer.encounter.domain.policy.DomainRandomSource
import java.time.Instant
import java.util.UUID

data class ValidatedTeamSnapshot(
    val teamId: UUID?,
    val playerId: UUID,
    val version: Long,
    val members: List<TeamMemberSnapshot>,
)

data class OutboxEventRecord(
    val id: UUID,
    val aggregateId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val correlationId: String?,
    val causationId: String?,
    val payloadJson: String,
    val status: OutboxStatus,
    val attemptCount: Int,
    val nextAttemptAt: Instant,
    val createdAt: Instant,
    val publishedAt: Instant?,
)

interface EncounterOptionRepository {
    fun acquirePlayerLock(playerId: UUID)
    fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): EncounterOptionSet?
    fun findPendingByPlayerIdForUpdate(playerId: UUID): EncounterOptionSet?
    fun findById(optionSetId: UUID): EncounterOptionSet?
    fun findByIdForUpdate(optionSetId: UUID): EncounterOptionSet?
    fun save(optionSet: EncounterOptionSet): EncounterOptionSet
}

interface EncounterRepository {
    fun findByPlayerIdAndStartKey(playerId: UUID, startIdempotencyKey: String): Encounter?
    fun findActiveByPlayerId(playerId: UUID): Encounter?
    fun findLatestCompletedIdByPlayerId(playerId: UUID): UUID?
    fun findById(encounterId: UUID): Encounter?
    fun findByIdForUpdate(encounterId: UUID): Encounter?
    fun save(encounter: Encounter): Encounter
}

interface EncounterActionRepository {
    fun findByEncounterIdAndCommandId(encounterId: UUID, commandId: UUID): EncounterActionRecord?
    fun findByEncounterIdAndIdempotencyKey(encounterId: UUID, idempotencyKey: String): EncounterActionRecord?
    fun findAllByEncounterIdOrderBySequence(encounterId: UUID): List<EncounterActionRecord>
    fun append(record: EncounterActionRecord): EncounterActionRecord
}

interface OutboxRepository {
    fun appendEncounterCompleted(
        eventId: UUID,
        completed: EncounterCompleted,
        correlationId: String?,
        causationId: String?,
        createdAt: Instant,
    )

    fun claimPendingBatch(limit: Int, now: Instant): List<OutboxEventRecord>
    fun markPublished(id: UUID, publishedAt: Instant)
    fun markRetryFailure(
        id: UUID,
        attemptCount: Int,
        nextAttemptAt: Instant,
        permanentFailure: Boolean,
    )

    fun countPending(): Long
    fun countFailed(): Long
}

interface CatalogGateway {
    fun listAllSpecies(): List<SpeciesCatalogSnapshot>
    fun findSpeciesById(speciesId: UUID): SpeciesCatalogSnapshot?
    fun loadTypeEffectiveness(): TypeEffectivenessLookup
}

interface TeamGateway {
    fun fetchAndValidateActiveTeam(playerId: UUID, lastCompletedEncounterId: UUID? = null): ValidatedTeamSnapshot
}

interface EventBrokerPublisher {
    fun publish(record: OutboxEventRecord)
}

interface RandomSource : DomainRandomSource

interface ClockPort {
    fun now(): Instant
}

interface CorrelationContextPort {
    fun currentCorrelationId(): String?
}

interface EncounterPolicySettings {
    fun minThreshold(): Int
    fun maxThreshold(): Int
    fun flightPenaltyChancePercent(): Int
    fun outboxBatchSize(): Int
    fun outboxMaxAttempts(): Int
}
