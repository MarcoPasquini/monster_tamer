package it.uni.monstertamer.economy.adapter.outbound.messaging

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import it.uni.monstertamer.economy.application.exception.InvalidSettlementEventException
import it.uni.monstertamer.economy.application.port.outbound.AbilitySnapshot
import it.uni.monstertamer.economy.application.port.outbound.BattleMonsterOutcome
import it.uni.monstertamer.economy.application.port.outbound.DefeatedOpponent
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement
import it.uni.monstertamer.economy.application.port.outbound.OpponentSnapshot
import it.uni.monstertamer.economy.application.port.outbound.TeamMemberSnapshot
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

@JsonIgnoreProperties(ignoreUnknown = true)
data class IntegrationEventEnvelopeV1(
    val eventId: String,
    val eventType: String,
    val eventVersion: Int,
    val occurredAt: Instant,
    val aggregateId: String,
    val correlationId: String,
    val causationId: String? = null,
    val payload: JsonNode,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CompletedMonsterOutcomeV1(val ownedMonsterId: String, val remainingHp: Int)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CompletedDefeatedOpponentV1(val speciesId: String, val level: Int)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CompletedAbilitySnapshotV1(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CompletedTeamMemberSnapshotV1(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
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
    val abilities: List<CompletedAbilitySnapshotV1>,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CompletedOpponentSnapshotV1(
    val speciesId: String,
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
    val abilities: List<CompletedAbilitySnapshotV1>,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class EncounterCompletedPayloadV1(
    val encounterId: String,
    val playerId: String,
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val teamMonsters: List<CompletedMonsterOutcomeV1>,
    val knockedOutOrder: List<String>? = emptyList(),
    val flightPenaltyMonsterId: String? = null,
    val defeatedOpponent: CompletedDefeatedOpponentV1? = null,
    val teamSnapshot: List<CompletedTeamMemberSnapshotV1>,
    val opponentSnapshot: CompletedOpponentSnapshotV1,
)

data class SerializedSettlementEvent(
    val eventId: UUID,
    val aggregateId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val correlationId: String,
    val causationId: String,
    val payloadJson: String,
)

@ApplicationScoped
class EncounterSettlementContractMapper(
    private val objectMapper: ObjectMapper,
) {
    fun decodeEnvelope(json: String): Pair<EncounterCompletedCommand, String> {
        try {
            val envelope = objectMapper.readValue(json, IntegrationEventEnvelopeV1::class.java)
            require(envelope.eventType == COMPLETED_EVENT_TYPE) { "Unsupported event type ${envelope.eventType}" }
            require(envelope.eventVersion == COMPLETED_EVENT_VERSION) { "Unsupported event version ${envelope.eventVersion}" }
            require(envelope.aggregateId == envelope.payload.get("encounterId")?.asText()) {
                "aggregateId must match payload encounterId"
            }
            require(envelope.correlationId.isNotBlank()) { "correlationId is required" }
            val payload = objectMapper.treeToValue(envelope.payload, EncounterCompletedPayloadV1::class.java)
            val command = toCommand(
                payload = payload,
                eventId = UUID.fromString(envelope.eventId),
                correlationId = envelope.correlationId,
                causationId = envelope.causationId,
            )
            validate(command)
            return command to objectMapper.writeValueAsString(envelope.payload)
        } catch (exception: InvalidSettlementEventException) {
            throw exception
        } catch (exception: RuntimeException) {
            throw InvalidSettlementEventException("Invalid EncounterCompletedV1 event", exception)
        }
    }

    fun decodeStoredCommand(entityJson: String, eventId: UUID, correlationId: String, causationId: String?): EncounterCompletedCommand =
        toCommand(objectMapper.readValue(entityJson, EncounterCompletedPayloadV1::class.java), eventId, correlationId, causationId)

    fun encodeCommand(command: EncounterCompletedCommand): String = objectMapper.writeValueAsString(toPayload(command))

    fun settlementCompleted(settlement: EncounterSettlement, outboxEventId: UUID, now: Instant): SerializedSettlementEvent {
        val command = settlement.command
        val consequence = requireNotNull(settlement.consequenceResult)
        val baseReward = requireNotNull(settlement.baseRewardCoins)
        val duplicateReward = requireNotNull(settlement.duplicateBonusCoins)
        val envelope = objectMapper.createObjectNode().apply {
            put("eventId", outboxEventId.toString())
            put("eventType", SETTLEMENT_EVENT_TYPE)
            put("eventVersion", SETTLEMENT_EVENT_VERSION)
            put("occurredAt", now.toString())
            put("aggregateId", settlement.id.toString())
            put("correlationId", command.correlationId)
            put("causationId", command.eventId.toString())
            set<ObjectNode>("payload", objectMapper.createObjectNode().apply {
                put("settlementId", settlement.id.toString())
                put("encounterId", command.encounterId.toString())
                put("playerId", command.playerId.toString())
                put("completedAt", command.completedAt.toString())
                put("outcome", command.outcome.name)
                put("totalTurns", command.totalTurns)
                put("threshold", command.threshold)
                set<ObjectNode>("reward", objectMapper.createObjectNode().apply {
                    put("baseCoins", baseReward)
                    put("duplicateBonusCoins", duplicateReward)
                    put("totalCoins", Math.addExact(baseReward, duplicateReward))
                    put("ruleVersion", settlement.rewardRule.version)
                    val transactionId = settlement.walletTransactionId
                    if (transactionId != null) {
                        put("walletTransactionId", transactionId.toString())
                    } else {
                        putNull("walletTransactionId")
                    }
                })
                set<ObjectNode>("teamSnapshot", objectMapper.valueToTree(toPayload(command).teamSnapshot))
                set<ObjectNode>("opponentSnapshot", objectMapper.valueToTree(toPayload(command).opponentSnapshot))
                set<JsonNode>("consequences", objectMapper.readTree(consequence.rawPayloadJson))
            })
        }
        return SerializedSettlementEvent(
            eventId = outboxEventId,
            aggregateId = settlement.id,
            eventType = SETTLEMENT_EVENT_TYPE,
            eventVersion = SETTLEMENT_EVENT_VERSION,
            correlationId = command.correlationId,
            causationId = command.eventId.toString(),
            payloadJson = objectMapper.writeValueAsString(envelope),
        )
    }

    private fun validate(command: EncounterCompletedCommand) {
        require(command.teamMonsters.isNotEmpty() && command.teamMonsters.size <= 3) { "teamMonsters must contain 1..3 entries" }
        require(command.teamMonsters.distinctBy { it.ownedMonsterId }.size == command.teamMonsters.size) {
            "teamMonsters cannot contain duplicates"
        }
        require(command.teamMonsters.all { it.remainingHp >= 0 }) { "remainingHp cannot be negative" }
        require(command.totalTurns >= 0) { "totalTurns cannot be negative" }
        require(command.opponentSnapshot.maxHp > 0) { "opponent maxHp must be positive" }
        require(command.threshold == command.opponentSnapshot.threshold) { "threshold must match opponent snapshot" }
        require(command.threshold >= 0) { "threshold cannot be negative" }
        if (command.outcome == EncounterOutcome.VICTORY) {
            requireNotNull(command.defeatedOpponent) { "defeatedOpponent is required for victory" }
            require(command.defeatedOpponent.speciesId == command.opponentSnapshot.speciesId) {
                "defeated opponent species must match snapshot"
            }
            require(command.defeatedOpponent.level == command.opponentSnapshot.level) {
                "defeated opponent level must match snapshot"
            }
        } else {
            require(command.defeatedOpponent == null) { "defeatedOpponent is only valid for victory" }
        }
        if (command.outcome != EncounterOutcome.FLIGHT) {
            require(command.flightPenaltyMonsterId == null) { "flightPenaltyMonsterId is only valid for flight" }
        }
        validateKnockedOutOrder(command)
    }

    private fun validateKnockedOutOrder(command: EncounterCompletedCommand) {
        require(command.knockedOutOrder.distinct().size == command.knockedOutOrder.size) {
            "knockedOutOrder cannot contain duplicates"
        }
        val outcomesById = command.teamMonsters.associateBy { it.ownedMonsterId }
        for (monsterId in command.knockedOutOrder) {
            val outcome = requireNotNull(outcomesById[monsterId]) {
                "knockedOutOrder entry must belong to teamMonsters"
            }
            require(outcome.remainingHp == 0) { "knockedOutOrder entry must have remainingHp == 0" }
            require(monsterId != command.flightPenaltyMonsterId) {
                "knockedOutOrder cannot contain flightPenaltyMonsterId"
            }
        }
    }

    private fun toCommand(
        payload: EncounterCompletedPayloadV1,
        eventId: UUID,
        correlationId: String,
        causationId: String?,
    ) = EncounterCompletedCommand(
        eventId = eventId,
        encounterId = UUID.fromString(payload.encounterId),
        playerId = UUID.fromString(payload.playerId),
        outcome = EncounterOutcome.valueOf(payload.outcome),
        completedAt = payload.completedAt,
        totalTurns = payload.totalTurns,
        threshold = payload.threshold,
        teamMonsters = payload.teamMonsters.map { BattleMonsterOutcome(UUID.fromString(it.ownedMonsterId), it.remainingHp) },
        knockedOutOrder = payload.knockedOutOrder.orEmpty().map(UUID::fromString),
        flightPenaltyMonsterId = payload.flightPenaltyMonsterId?.let(UUID::fromString),
        defeatedOpponent = payload.defeatedOpponent?.let { DefeatedOpponent(UUID.fromString(it.speciesId), it.level) },
        teamSnapshot = payload.teamSnapshot.map(::toTeamMember),
        opponentSnapshot = toOpponent(payload.opponentSnapshot),
        correlationId = correlationId,
        causationId = causationId,
    )

    private fun toPayload(command: EncounterCompletedCommand) = EncounterCompletedPayloadV1(
        encounterId = command.encounterId.toString(),
        playerId = command.playerId.toString(),
        outcome = command.outcome.name,
        completedAt = command.completedAt,
        totalTurns = command.totalTurns,
        threshold = command.threshold,
        teamMonsters = command.teamMonsters.map { CompletedMonsterOutcomeV1(it.ownedMonsterId.toString(), it.remainingHp) },
        knockedOutOrder = command.knockedOutOrder.map { it.toString() },
        flightPenaltyMonsterId = command.flightPenaltyMonsterId?.toString(),
        defeatedOpponent = command.defeatedOpponent?.let { CompletedDefeatedOpponentV1(it.speciesId.toString(), it.level) },
        teamSnapshot = command.teamSnapshot.map(::toTeamMemberV1),
        opponentSnapshot = toOpponentV1(command.opponentSnapshot),
    )

    private fun toTeamMember(member: CompletedTeamMemberSnapshotV1) = TeamMemberSnapshot(
        slotPosition = member.slotPosition,
        ownedMonsterId = UUID.fromString(member.ownedMonsterId),
        speciesId = UUID.fromString(member.speciesId),
        speciesCode = member.speciesCode,
        speciesName = member.speciesName,
        elementType = member.elementType,
        imageUrl = member.imageUrl,
        level = member.level,
        initialHp = member.initialHp,
        remainingHp = member.remainingHp,
        maxHp = member.maxHp,
        attack = member.attack,
        speed = member.speed,
        abilities = member.abilities.map(::toAbility),
    )

    private fun toTeamMemberV1(member: TeamMemberSnapshot) = CompletedTeamMemberSnapshotV1(
        slotPosition = member.slotPosition,
        ownedMonsterId = member.ownedMonsterId.toString(),
        speciesId = member.speciesId.toString(),
        speciesCode = member.speciesCode,
        speciesName = member.speciesName,
        elementType = member.elementType,
        imageUrl = member.imageUrl,
        level = member.level,
        initialHp = member.initialHp,
        remainingHp = member.remainingHp,
        maxHp = member.maxHp,
        attack = member.attack,
        speed = member.speed,
        abilities = member.abilities.map(::toAbilityV1),
    )

    private fun toOpponent(opponent: CompletedOpponentSnapshotV1) = OpponentSnapshot(
        speciesId = UUID.fromString(opponent.speciesId),
        speciesCode = opponent.speciesCode,
        speciesName = opponent.speciesName,
        elementType = opponent.elementType,
        description = opponent.description,
        imageUrl = opponent.imageUrl,
        level = opponent.level,
        threshold = opponent.threshold,
        maxHp = opponent.maxHp,
        attack = opponent.attack,
        speed = opponent.speed,
        abilities = opponent.abilities.map(::toAbility),
    )

    private fun toOpponentV1(opponent: OpponentSnapshot) = CompletedOpponentSnapshotV1(
        speciesId = opponent.speciesId.toString(),
        speciesCode = opponent.speciesCode,
        speciesName = opponent.speciesName,
        elementType = opponent.elementType,
        description = opponent.description,
        imageUrl = opponent.imageUrl,
        level = opponent.level,
        threshold = opponent.threshold,
        maxHp = opponent.maxHp,
        attack = opponent.attack,
        speed = opponent.speed,
        abilities = opponent.abilities.map(::toAbilityV1),
    )

    private fun toAbility(ability: CompletedAbilitySnapshotV1) = AbilitySnapshot(
        id = UUID.fromString(ability.id),
        code = ability.code,
        name = ability.name,
        type = ability.type,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun toAbilityV1(ability: AbilitySnapshot) = CompletedAbilitySnapshotV1(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    companion object {
        const val COMPLETED_EVENT_TYPE = "encounter.completed.v1"
        const val COMPLETED_EVENT_VERSION = 1
        const val SETTLEMENT_EVENT_TYPE = "encounter.settlement.completed.v1"
        const val SETTLEMENT_EVENT_VERSION = 1
    }
}
