package it.uni.monstertamer.history.adapter.inbound.messaging

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.history.application.command.RecordEncounterHistoryCommand
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.history.domain.model.AbilitySnapshot
import it.uni.monstertamer.history.domain.model.AcquisitionOutcome
import it.uni.monstertamer.history.domain.model.ConsequenceSummary
import it.uni.monstertamer.history.domain.model.ElementType
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.LostMonsterSnapshot
import it.uni.monstertamer.history.domain.model.MonsterStatus
import it.uni.monstertamer.history.domain.model.OpponentSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.SettledMonsterSnapshot
import it.uni.monstertamer.history.domain.model.TeamMemberSnapshot
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

@JsonIgnoreProperties(ignoreUnknown = true)
data class EncounterSettlementCompletedV1(
    val eventId: String? = null,
    val eventType: String? = null,
    val eventVersion: Int? = null,
    val occurredAt: Instant? = null,
    val aggregateId: String? = null,
    val correlationId: String? = null,
    val causationId: String? = null,
    val payload: EncounterSettlementCompletedPayloadV1? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class EncounterSettlementCompletedPayloadV1(
    val settlementId: String? = null,
    val encounterId: String? = null,
    val playerId: String? = null,
    val outcome: String? = null,
    val completedAt: Instant? = null,
    val settledAt: Instant? = null,
    val totalTurns: Int? = null,
    val threshold: Int? = null,
    val opponentSnapshot: SettledOpponentSnapshotV1? = null,
    val teamSnapshot: List<SettledTeamMemberSnapshotV1>? = null,
    val reward: SettledRewardsV1? = null,
    val rewards: SettledRewardsV1? = null,
    val consequences: SettledConsequencesV1? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledAbilitySnapshotV1(
    val id: String? = null,
    val code: String? = null,
    val name: String? = null,
    val type: String? = null,
    val power: Int? = null,
    val accuracy: Int? = null,
    val description: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledOpponentSnapshotV1(
    val speciesId: String? = null,
    val speciesCode: String? = null,
    val speciesName: String? = null,
    val elementType: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    val level: Int? = null,
    val threshold: Int? = null,
    val maxHp: Int? = null,
    val attack: Int? = null,
    val speed: Int? = null,
    val abilities: List<SettledAbilitySnapshotV1>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledTeamMemberSnapshotV1(
    val slotPosition: Int? = null,
    val ownedMonsterId: String? = null,
    val speciesId: String? = null,
    val speciesCode: String? = null,
    val speciesName: String? = null,
    val elementType: String? = null,
    val imageUrl: String? = null,
    val level: Int? = null,
    val initialHp: Int? = null,
    val remainingHp: Int? = null,
    val maxHp: Int? = null,
    val attack: Int? = null,
    val speed: Int? = null,
    val abilities: List<SettledAbilitySnapshotV1>? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledRewardsV1(
    val totalCoins: Long? = null,
    val baseCoins: Long? = null,
    val duplicateBonusCoins: Long? = null,
    val walletTransactionId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledMonsterV1(
    val id: String? = null,
    val ownedMonsterId: String? = null,
    val speciesId: String? = null,
    val speciesCode: String? = null,
    val speciesName: String? = null,
    val elementType: String? = null,
    val imageUrl: String? = null,
    val level: Int? = null,
    val currentHp: Int? = null,
    val maxHp: Int? = null,
    val attack: Int? = null,
    val speed: Int? = null,
    val status: String? = null,
    val previousLevel: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledLostMonsterV1(
    val id: String? = null,
    val ownedMonsterId: String? = null,
    val speciesId: String? = null,
    val speciesCode: String? = null,
    val speciesName: String? = null,
    val elementType: String? = null,
    val imageUrl: String? = null,
    val level: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class SettledConsequencesV1(
    val acquisitionOutcome: String? = null,
    val acquiredMonster: SettledMonsterV1? = null,
    val upgradedMonster: SettledMonsterV1? = null,
    val duplicateSpeciesId: String? = null,
    val lostMonsters: List<SettledLostMonsterV1>? = null,
    val lostMonsterIds: List<String>? = null,
    val knockedDownMonsters: List<SettledMonsterV1>? = null,
)

@ApplicationScoped
class EncounterSettlementCompletedV1Parser(
    private val objectMapper: ObjectMapper,
) {
    fun parse(rawJson: String): RecordEncounterHistoryCommand {
        val envelope = try {
            objectMapper.readValue(rawJson, EncounterSettlementCompletedV1::class.java)
        } catch (exception: JsonProcessingException) {
            throw InvalidIntegrationEventException("Malformed EncounterSettlementCompletedV1 JSON", exception)
        }

        val eventType = requireNonBlank(envelope.eventType, "eventType")
        if (eventType != EXPECTED_EVENT_TYPE) {
            throw InvalidIntegrationEventException(
                "Unsupported eventType '$eventType'; expected '$EXPECTED_EVENT_TYPE'",
            )
        }
        val eventVersion = envelope.eventVersion
            ?: throw InvalidIntegrationEventException("eventVersion is required")
        if (eventVersion != EXPECTED_EVENT_VERSION) {
            throw InvalidIntegrationEventException(
                "Unsupported eventVersion $eventVersion; expected $EXPECTED_EVENT_VERSION",
            )
        }

        val eventId = requireUuid(envelope.eventId, "eventId")
        val aggregateId = requireUuid(envelope.aggregateId, "aggregateId")
        val occurredAt = envelope.occurredAt
            ?: throw InvalidIntegrationEventException("occurredAt is required")
        val payload = envelope.payload
            ?: throw InvalidIntegrationEventException("payload is required")

        val settlementId = requireUuid(payload.settlementId, "payload.settlementId")
        val encounterId = requireUuid(payload.encounterId, "payload.encounterId")
        if (aggregateId != settlementId) {
            throw InvalidIntegrationEventException(
                "Envelope aggregateId '$aggregateId' must match payload.settlementId '$settlementId'",
            )
        }
        val playerId = requireUuid(payload.playerId, "payload.playerId")
        val completedAt = payload.completedAt
            ?: throw InvalidIntegrationEventException("payload.completedAt is required")
        val settledAt = payload.settledAt ?: occurredAt
        val totalTurns = payload.totalTurns
            ?: throw InvalidIntegrationEventException("payload.totalTurns is required")
        val threshold = payload.threshold
            ?: throw InvalidIntegrationEventException("payload.threshold is required")

        return try {
            val outcome = EncounterOutcome.parse(requireNonBlank(payload.outcome, "payload.outcome"), "payload.outcome")
            val opponent = mapOpponent(
                payload.opponentSnapshot
                    ?: throw InvalidIntegrationEventException("payload.opponentSnapshot is required"),
            )
            val teamList = payload.teamSnapshot
                ?: throw InvalidIntegrationEventException("payload.teamSnapshot is required")
            val team = teamList.map(::mapTeamMember)
            val rewards = mapRewards(
                payload.reward
                    ?: payload.rewards
                    ?: throw InvalidIntegrationEventException("payload.reward is required"),
            )
            val consequences = mapConsequences(
                payload.consequences ?: throw InvalidIntegrationEventException("payload.consequences is required"),
                team,
            )

            RecordEncounterHistoryCommand(
                eventId = eventId,
                eventType = eventType,
                eventVersion = eventVersion,
                occurredAt = occurredAt,
                correlationId = envelope.correlationId?.trim()?.takeIf { it.isNotEmpty() },
                causationId = envelope.causationId?.trim()?.takeIf { it.isNotEmpty() },
                settlementId = settlementId,
                encounterId = encounterId,
                playerId = playerId,
                outcome = outcome,
                completedAt = completedAt,
                settledAt = settledAt,
                totalTurns = totalTurns,
                threshold = threshold,
                opponent = opponent,
                team = team,
                rewards = rewards,
                consequences = consequences,
            )
        } catch (exception: DomainValidationException) {
            throw InvalidIntegrationEventException(exception.message, exception)
        }
    }

    private fun mapAbility(dto: SettledAbilitySnapshotV1): AbilitySnapshot = AbilitySnapshot(
        id = requireUuid(dto.id, "abilities.id"),
        code = requireNonBlank(dto.code, "abilities.code"),
        name = requireNonBlank(dto.name, "abilities.name"),
        type = ElementType.parse(requireNonBlank(dto.type, "abilities.type"), "abilities.type"),
        power = dto.power ?: throw InvalidIntegrationEventException("abilities.power is required"),
        accuracy = dto.accuracy ?: throw InvalidIntegrationEventException("abilities.accuracy is required"),
        description = dto.description.orEmpty(),
    )

    private fun mapOpponent(dto: SettledOpponentSnapshotV1): OpponentSnapshot = OpponentSnapshot(
        speciesId = requireUuid(dto.speciesId, "opponentSnapshot.speciesId"),
        speciesCode = requireNonBlank(dto.speciesCode, "opponentSnapshot.speciesCode"),
        speciesName = requireNonBlank(dto.speciesName, "opponentSnapshot.speciesName"),
        elementType = ElementType.parse(
            requireNonBlank(dto.elementType, "opponentSnapshot.elementType"),
            "opponentSnapshot.elementType",
        ),
        description = dto.description.orEmpty(),
        imageUrl = requireNonBlank(dto.imageUrl, "opponentSnapshot.imageUrl"),
        level = dto.level ?: throw InvalidIntegrationEventException("opponentSnapshot.level is required"),
        threshold = dto.threshold ?: throw InvalidIntegrationEventException("opponentSnapshot.threshold is required"),
        maxHp = dto.maxHp ?: throw InvalidIntegrationEventException("opponentSnapshot.maxHp is required"),
        attack = dto.attack ?: throw InvalidIntegrationEventException("opponentSnapshot.attack is required"),
        speed = dto.speed ?: throw InvalidIntegrationEventException("opponentSnapshot.speed is required"),
        abilities = (dto.abilities ?: throw InvalidIntegrationEventException("opponentSnapshot.abilities is required"))
            .map(::mapAbility),
    )

    private fun mapTeamMember(dto: SettledTeamMemberSnapshotV1): TeamMemberSnapshot = TeamMemberSnapshot(
        slotPosition = dto.slotPosition
            ?: throw InvalidIntegrationEventException("teamSnapshot.slotPosition is required"),
        ownedMonsterId = requireUuid(dto.ownedMonsterId, "teamSnapshot.ownedMonsterId"),
        speciesId = requireUuid(dto.speciesId, "teamSnapshot.speciesId"),
        speciesCode = requireNonBlank(dto.speciesCode, "teamSnapshot.speciesCode"),
        speciesName = requireNonBlank(dto.speciesName, "teamSnapshot.speciesName"),
        elementType = ElementType.parse(
            requireNonBlank(dto.elementType, "teamSnapshot.elementType"),
            "teamSnapshot.elementType",
        ),
        imageUrl = requireNonBlank(dto.imageUrl, "teamSnapshot.imageUrl"),
        level = dto.level ?: throw InvalidIntegrationEventException("teamSnapshot.level is required"),
        initialHp = dto.initialHp ?: throw InvalidIntegrationEventException("teamSnapshot.initialHp is required"),
        remainingHp = dto.remainingHp ?: throw InvalidIntegrationEventException("teamSnapshot.remainingHp is required"),
        maxHp = dto.maxHp ?: throw InvalidIntegrationEventException("teamSnapshot.maxHp is required"),
        attack = dto.attack ?: throw InvalidIntegrationEventException("teamSnapshot.attack is required"),
        speed = dto.speed ?: throw InvalidIntegrationEventException("teamSnapshot.speed is required"),
        abilities = (dto.abilities ?: throw InvalidIntegrationEventException("teamSnapshot.abilities is required"))
            .map(::mapAbility),
    )

    private fun mapRewards(dto: SettledRewardsV1): RewardSummary {
        val baseCoins = dto.baseCoins ?: 0L
        val duplicateBonusCoins = dto.duplicateBonusCoins ?: 0L
        val totalCoins = dto.totalCoins ?: try {
            Math.addExact(baseCoins, duplicateBonusCoins)
        } catch (exception: ArithmeticException) {
            throw InvalidIntegrationEventException("rewards coin total overflows 64-bit integer", exception)
        }
        val walletTransactionId = dto.walletTransactionId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            requireUuid(it, "rewards.walletTransactionId")
        }
        return RewardSummary(
            totalCoins = totalCoins,
            baseCoins = baseCoins,
            duplicateBonusCoins = duplicateBonusCoins,
            walletTransactionId = walletTransactionId,
        )
    }

    private fun mapSettledMonster(dto: SettledMonsterV1, fieldPrefix: String): SettledMonsterSnapshot =
        SettledMonsterSnapshot(
            ownedMonsterId = requireUuid(dto.ownedMonsterId ?: dto.id, "$fieldPrefix.ownedMonsterId"),
            speciesId = requireUuid(dto.speciesId, "$fieldPrefix.speciesId"),
            speciesCode = requireNonBlank(dto.speciesCode, "$fieldPrefix.speciesCode"),
            speciesName = requireNonBlank(dto.speciesName, "$fieldPrefix.speciesName"),
            elementType = ElementType.parse(
                requireNonBlank(dto.elementType, "$fieldPrefix.elementType"),
                "$fieldPrefix.elementType",
            ),
            imageUrl = requireNonBlank(dto.imageUrl, "$fieldPrefix.imageUrl"),
            level = dto.level ?: throw InvalidIntegrationEventException("$fieldPrefix.level is required"),
            currentHp = dto.currentHp ?: throw InvalidIntegrationEventException("$fieldPrefix.currentHp is required"),
            maxHp = dto.maxHp ?: throw InvalidIntegrationEventException("$fieldPrefix.maxHp is required"),
            attack = dto.attack ?: throw InvalidIntegrationEventException("$fieldPrefix.attack is required"),
            speed = dto.speed ?: throw InvalidIntegrationEventException("$fieldPrefix.speed is required"),
            status = MonsterStatus.parse(
                requireNonBlank(dto.status, "$fieldPrefix.status"),
                "$fieldPrefix.status",
            ),
            previousLevel = dto.previousLevel,
        )

    private fun mapConsequences(
        dto: SettledConsequencesV1,
        team: List<TeamMemberSnapshot>,
    ): ConsequenceSummary {
        val acquisitionOutcome = AcquisitionOutcome.parse(
            requireNonBlank(dto.acquisitionOutcome, "consequences.acquisitionOutcome"),
            "consequences.acquisitionOutcome",
        )
        val teamById = team.associateBy { it.ownedMonsterId }
        val lostMonsters = resolveLostMonsters(dto, teamById)
        val knockedDownMonsters = dto.knockedDownMonsters.orEmpty().map {
            mapSettledMonster(it, "consequences.knockedDownMonsters")
        }
        return ConsequenceSummary(
            acquisitionOutcome = acquisitionOutcome,
            acquiredMonster = dto.acquiredMonster?.let { mapSettledMonster(it, "consequences.acquiredMonster") },
            upgradedMonster = dto.upgradedMonster?.let { mapSettledMonster(it, "consequences.upgradedMonster") },
            duplicateSpeciesId = dto.duplicateSpeciesId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                requireUuid(it, "consequences.duplicateSpeciesId")
            },
            lostMonsters = lostMonsters,
            knockedDownMonsters = knockedDownMonsters,
        )
    }

    private fun resolveLostMonsters(
        dto: SettledConsequencesV1,
        teamById: Map<UUID, TeamMemberSnapshot>,
    ): List<LostMonsterSnapshot> {
        val explicitSnapshots = dto.lostMonsters?.map { item ->
            LostMonsterSnapshot(
                ownedMonsterId = requireUuid(item.ownedMonsterId ?: item.id, "consequences.lostMonsters.ownedMonsterId"),
                speciesId = requireUuid(item.speciesId, "consequences.lostMonsters.speciesId"),
                speciesCode = requireNonBlank(item.speciesCode, "consequences.lostMonsters.speciesCode"),
                speciesName = requireNonBlank(item.speciesName, "consequences.lostMonsters.speciesName"),
                elementType = ElementType.parse(
                    requireNonBlank(item.elementType, "consequences.lostMonsters.elementType"),
                    "consequences.lostMonsters.elementType",
                ),
                imageUrl = requireNonBlank(item.imageUrl, "consequences.lostMonsters.imageUrl"),
                level = item.level
                    ?: throw InvalidIntegrationEventException("consequences.lostMonsters.level is required"),
            )
        }
        val explicitIds = dto.lostMonsterIds?.map { requireUuid(it, "consequences.lostMonsterIds") }

        return when {
            !explicitSnapshots.isNullOrEmpty() -> {
                if (explicitIds != null && explicitIds.toSet() != explicitSnapshots.map { it.ownedMonsterId }.toSet()) {
                    throw InvalidIntegrationEventException(
                        "consequences.lostMonsters and consequences.lostMonsterIds do not match",
                    )
                }
                explicitSnapshots
            }
            !explicitIds.isNullOrEmpty() -> explicitIds.map { monsterId ->
                val member = teamById[monsterId]
                    ?: throw InvalidIntegrationEventException(
                        "Lost monster '$monsterId' in consequences.lostMonsterIds is not present in teamSnapshot",
                    )
                LostMonsterSnapshot(
                    ownedMonsterId = member.ownedMonsterId,
                    speciesId = member.speciesId,
                    speciesCode = member.speciesCode,
                    speciesName = member.speciesName,
                    elementType = member.elementType,
                    imageUrl = member.imageUrl,
                    level = member.level,
                )
            }
            else -> emptyList()
        }
    }

    private fun requireNonBlank(raw: String?, field: String): String =
        raw?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw InvalidIntegrationEventException("$field is required and must not be blank")

    private fun requireUuid(raw: String?, field: String): UUID {
        val value = requireNonBlank(raw, field)
        return try {
            UUID.fromString(value)
        } catch (exception: IllegalArgumentException) {
            throw InvalidIntegrationEventException("$field must be a valid UUID", exception)
        }
    }

    companion object {
        const val EXPECTED_EVENT_TYPE = "encounter.settlement.completed.v1"
        const val EXPECTED_EVENT_VERSION = 1
    }
}
