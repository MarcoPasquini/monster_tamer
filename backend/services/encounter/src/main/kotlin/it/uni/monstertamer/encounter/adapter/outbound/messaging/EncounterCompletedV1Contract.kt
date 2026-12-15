package it.uni.monstertamer.encounter.adapter.outbound.messaging

import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

data class IntegrationEventEnvelope<T>(
    val eventId: String,
    val eventType: String,
    val eventVersion: Int,
    val occurredAt: Instant,
    val aggregateId: String,
    val correlationId: String,
    val causationId: String?,
    val payload: T,
)

data class CompletedMonsterOutcomeV1(
    val ownedMonsterId: String,
    val remainingHp: Int,
)

data class CompletedDefeatedOpponentV1(
    val speciesId: String,
    val level: Int,
)

data class CompletedAbilitySnapshotV1(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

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

data class EncounterCompletedPayloadV1(
    val encounterId: String,
    val playerId: String,
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val teamMonsters: List<CompletedMonsterOutcomeV1>,
    val knockedOutOrder: List<String> = emptyList(),
    val flightPenaltyMonsterId: String?,
    val defeatedOpponent: CompletedDefeatedOpponentV1?,
    val teamSnapshot: List<CompletedTeamMemberSnapshotV1>,
    val opponentSnapshot: CompletedOpponentSnapshotV1,
)

@ApplicationScoped
class EncounterCompletedV1Serializer(
    private val objectMapper: ObjectMapper,
) {
    fun serialize(
        eventId: UUID,
        completed: EncounterCompleted,
        correlationId: String?,
        causationId: String?,
    ): String {
        val remainingById = completed.teamMonsters.associate { it.ownedMonsterId to it.remainingHp }
        val payload = EncounterCompletedPayloadV1(
            encounterId = completed.encounterId.toString(),
            playerId = completed.playerId.toString(),
            outcome = completed.outcome.name,
            completedAt = completed.completedAt,
            totalTurns = completed.totalTurns,
            threshold = completed.threshold,
            teamMonsters = completed.teamMonsters.map {
                CompletedMonsterOutcomeV1(
                    ownedMonsterId = it.ownedMonsterId.toString(),
                    remainingHp = it.remainingHp,
                )
            },
            knockedOutOrder = completed.knockedOutOrder.map { it.toString() },
            flightPenaltyMonsterId = completed.flightPenaltyMonsterId?.toString(),
            defeatedOpponent = completed.defeatedOpponent?.let {
                CompletedDefeatedOpponentV1(
                    speciesId = it.speciesId.toString(),
                    level = it.level,
                )
            },
            teamSnapshot = completed.teamSnapshot.map { member ->
                CompletedTeamMemberSnapshotV1(
                    slotPosition = member.slotPosition,
                    ownedMonsterId = member.ownedMonsterId.toString(),
                    speciesId = member.speciesId.toString(),
                    speciesCode = member.speciesCode,
                    speciesName = member.speciesName,
                    elementType = member.elementType.name,
                    imageUrl = member.imageUrl,
                    level = member.level,
                    initialHp = member.initialHp,
                    remainingHp = remainingById.getValue(member.ownedMonsterId),
                    maxHp = member.maxHp,
                    attack = member.attack,
                    speed = member.speed,
                    abilities = member.abilities.map { ab ->
                        CompletedAbilitySnapshotV1(
                            id = ab.id.toString(),
                            code = ab.code,
                            name = ab.name,
                            type = ab.type.name,
                            power = ab.power,
                            accuracy = ab.accuracy,
                            description = ab.description,
                        )
                    },
                )
            },
            opponentSnapshot = CompletedOpponentSnapshotV1(
                speciesId = completed.opponentSnapshot.speciesId.toString(),
                speciesCode = completed.opponentSnapshot.speciesCode,
                speciesName = completed.opponentSnapshot.speciesName,
                elementType = completed.opponentSnapshot.elementType.name,
                description = completed.opponentSnapshot.description,
                imageUrl = completed.opponentSnapshot.imageUrl,
                level = completed.opponentSnapshot.level,
                threshold = completed.opponentSnapshot.threshold,
                maxHp = completed.opponentSnapshot.maxHp,
                attack = completed.opponentSnapshot.attack,
                speed = completed.opponentSnapshot.speed,
                abilities = completed.opponentSnapshot.abilities.map { ab ->
                    CompletedAbilitySnapshotV1(
                        id = ab.id.toString(),
                        code = ab.code,
                        name = ab.name,
                        type = ab.type.name,
                        power = ab.power,
                        accuracy = ab.accuracy,
                        description = ab.description,
                    )
                },
            ),
        )
        val envelope = IntegrationEventEnvelope(
            eventId = eventId.toString(),
            eventType = EVENT_TYPE,
            eventVersion = EVENT_VERSION,
            occurredAt = completed.completedAt,
            aggregateId = completed.encounterId.toString(),
            correlationId = correlationId ?: UUID.randomUUID().toString(),
            causationId = causationId,
            payload = payload,
        )
        return objectMapper.writeValueAsString(envelope)
    }

    companion object {
        const val EVENT_TYPE = "encounter.completed.v1"
        const val EVENT_VERSION = 1
    }
}
