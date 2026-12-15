package it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterActionJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterOptionSetJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.OutboxEventJpaEntity
import it.uni.monstertamer.encounter.application.port.outbound.OutboxEventRecord
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.ActionResultSnapshot
import it.uni.monstertamer.encounter.domain.model.ActionType
import it.uni.monstertamer.encounter.domain.model.BattleMonster
import it.uni.monstertamer.encounter.domain.model.CombatSide
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.EncounterPhase
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OpponentBattleState
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.PlayerAction
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.model.TurnStepEvent
import it.uni.monstertamer.encounter.domain.model.TurnSummary
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class EncounterPersistenceMapper(
    private val objectMapper: ObjectMapper,
) {
    fun applyOptionSet(entity: EncounterOptionSetJpaEntity, domain: EncounterOptionSet) {
        entity.id = domain.id
        entity.playerId = domain.playerId
        entity.status = domain.status
        entity.lockedSpeciesId = domain.lockedSpeciesId
        entity.lockedThreshold = domain.lockedThreshold
        entity.teamLevelsFingerprint = domain.teamLevelsFingerprint
        entity.teamVersion = domain.teamVersion
        entity.optionPayload = objectMapper.writeValueAsString(toJsonDto(domain.opponent))
        entity.idempotencyKey = domain.idempotencyKey
        entity.requestFingerprint = domain.requestFingerprint
        entity.createdAt = domain.createdAt
        entity.updatedAt = domain.updatedAt
    }

    fun toDomain(entity: EncounterOptionSetJpaEntity): EncounterOptionSet {
        val opponentDto = objectMapper.readValue(entity.optionPayload, OpponentSnapshotJsonDto::class.java)
        return EncounterOptionSet(
            id = entity.id,
            playerId = entity.playerId,
            status = entity.status,
            lockedSpeciesId = entity.lockedSpeciesId,
            lockedThreshold = entity.lockedThreshold,
            teamLevelsFingerprint = entity.teamLevelsFingerprint,
            teamVersion = entity.teamVersion,
            opponent = toDomain(opponentDto),
            idempotencyKey = entity.idempotencyKey,
            requestFingerprint = entity.requestFingerprint,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
        )
    }

    fun applyEncounter(entity: EncounterJpaEntity, domain: Encounter) {
        entity.id = domain.id
        entity.playerId = domain.playerId
        entity.optionSetId = domain.optionSetId
        entity.status = domain.status
        entity.phase = domain.phase
        entity.version = domain.version
        entity.turnNumber = domain.turnNumber
        entity.nextActionSequence = domain.nextActionSequence
        entity.threshold = domain.threshold
        entity.activeMonsterId = domain.activeMonsterId
        entity.flightPenaltyMonsterId = domain.flightPenaltyMonsterId
        entity.startIdempotencyKey = domain.startIdempotencyKey
        entity.startFingerprint = domain.startFingerprint
        entity.teamSnapshotJson = objectMapper.writeValueAsString(domain.teamSnapshot.map { toJsonDto(it) })
        entity.opponentSnapshotJson = objectMapper.writeValueAsString(toJsonDto(domain.opponentSnapshot))
        entity.battleStateJson = objectMapper.writeValueAsString(
            BattleStateJsonDto(
                opponentCurrentHp = domain.opponent.currentHp,
                teamStates = domain.teamMonsters.map {
                    BattleMonsterStateJsonDto(
                        slotPosition = it.slotPosition,
                        ownedMonsterId = it.ownedMonsterId.toString(),
                        currentHp = it.currentHp,
                    )
                },
                knockedOutMonsterIds = domain.knockedOutMonsterIds.map { it.toString() },
                typeEffectiveness = domain.typeEffectiveness.toSnapshotMap().map { (pair, bp) ->
                    TypeEffectivenessPairJsonDto(
                        attackingType = pair.first.name,
                        defendingType = pair.second.name,
                        basisPoints = bp,
                    )
                },
            ),
        )
        entity.lastTurnSummaryJson = domain.lastTurnSummary?.let { objectMapper.writeValueAsString(toJsonDto(it)) }
        entity.startedAt = domain.startedAt
        entity.updatedAt = domain.updatedAt
        entity.completedAt = domain.completedAt
    }

    fun toDomain(entity: EncounterJpaEntity): Encounter {
        val teamSnapshotDtos = objectMapper.readValue(
            entity.teamSnapshotJson,
            TEAM_SNAPSHOT_LIST_TYPE,
        )
        val teamSnapshot = teamSnapshotDtos.map { toDomain(it) }.sortedBy { it.slotPosition }
        val opponentSnapshot = toDomain(
            objectMapper.readValue(entity.opponentSnapshotJson, OpponentSnapshotJsonDto::class.java),
        )
        val battleState = objectMapper.readValue(entity.battleStateJson, BattleStateJsonDto::class.java)
        val currentHpByMonster = battleState.teamStates.associate { UUID.fromString(it.ownedMonsterId) to it.currentHp }
        val teamMonsters = teamSnapshot.map { snap ->
            BattleMonster.fromSnapshot(snap).copy(
                currentHp = currentHpByMonster.getValue(snap.ownedMonsterId),
            )
        }
        val effectivenessMap = battleState.typeEffectiveness.associate { entry ->
            (ElementType.parse(entry.attackingType) to ElementType.parse(entry.defendingType)) to entry.basisPoints
        }
        val lastSummary = entity.lastTurnSummaryJson?.let {
            toDomain(objectMapper.readValue(it, TurnSummaryJsonDto::class.java))
        }
        return Encounter(
            id = entity.id,
            playerId = entity.playerId,
            optionSetId = entity.optionSetId,
            status = entity.status,
            phase = entity.phase,
            version = entity.version,
            turnNumber = entity.turnNumber,
            nextActionSequence = entity.nextActionSequence,
            threshold = entity.threshold,
            activeMonsterId = entity.activeMonsterId,
            flightPenaltyMonsterId = entity.flightPenaltyMonsterId,
            startIdempotencyKey = entity.startIdempotencyKey,
            startFingerprint = entity.startFingerprint,
            teamSnapshot = teamSnapshot,
            opponentSnapshot = opponentSnapshot,
            teamMonsters = teamMonsters,
            knockedOutMonsterIds = battleState.knockedOutMonsterIds.orEmpty().map(UUID::fromString),
            opponent = OpponentBattleState(snapshot = opponentSnapshot, currentHp = battleState.opponentCurrentHp),
            typeEffectiveness = TypeEffectivenessLookup(effectivenessMap),
            lastTurnSummary = lastSummary,
            startedAt = entity.startedAt,
            updatedAt = entity.updatedAt,
            completedAt = entity.completedAt,
        )
    }

    fun toEntity(domain: EncounterActionRecord): EncounterActionJpaEntity {
        val entity = EncounterActionJpaEntity()
        entity.id = domain.id
        entity.encounterId = domain.encounterId
        entity.sequenceNumber = domain.sequenceNumber
        entity.commandId = domain.commandId
        entity.idempotencyKey = domain.idempotencyKey
        entity.requestFingerprint = domain.requestFingerprint
        entity.actionType = domain.action.type
        entity.actionPayloadJson = objectMapper.writeValueAsString(toJsonDto(domain.action))
        entity.summaryPayloadJson = objectMapper.writeValueAsString(toJsonDto(domain.summary))
        entity.stateAfterPayloadJson = objectMapper.writeValueAsString(toJsonDto(domain.stateAfterAction))
        entity.createdAt = domain.createdAt
        return entity
    }

    fun toDomain(entity: EncounterActionJpaEntity, teamSnapshot: List<TeamMemberSnapshot>): EncounterActionRecord {
        val actionDto = objectMapper.readValue(entity.actionPayloadJson, PlayerActionJsonDto::class.java)
        val summaryDto = objectMapper.readValue(entity.summaryPayloadJson, TurnSummaryJsonDto::class.java)
        val stateDto = objectMapper.readValue(entity.stateAfterPayloadJson, ActionResultSnapshotJsonDto::class.java)
        val hpById = stateDto.teamStates.associate { UUID.fromString(it.ownedMonsterId) to it.currentHp }
        val reconstructedTeam = teamSnapshot.sortedBy { it.slotPosition }.map { snap ->
            BattleMonster.fromSnapshot(snap).copy(
                currentHp = hpById.getValue(snap.ownedMonsterId),
            )
        }
        return EncounterActionRecord(
            id = entity.id,
            encounterId = entity.encounterId,
            sequenceNumber = entity.sequenceNumber,
            commandId = entity.commandId,
            idempotencyKey = entity.idempotencyKey,
            requestFingerprint = entity.requestFingerprint,
            action = toDomain(actionDto),
            summary = toDomain(summaryDto),
            stateAfterAction = ActionResultSnapshot(
                status = EncounterStatus.valueOf(stateDto.status),
                phase = EncounterPhase.valueOf(stateDto.phase),
                version = stateDto.version,
                turnNumber = stateDto.turnNumber,
                activeMonsterId = UUID.fromString(stateDto.activeMonsterId),
                flightPenaltyMonsterId = stateDto.flightPenaltyMonsterId?.let(UUID::fromString),
                teamMonsters = reconstructedTeam,
                opponentCurrentHp = stateDto.opponentCurrentHp,
                updatedAt = Instant.parse(stateDto.updatedAt),
                completedAt = stateDto.completedAt?.let(Instant::parse),
            ),
            createdAt = entity.createdAt,
        )
    }

    fun toRecord(entity: OutboxEventJpaEntity): OutboxEventRecord = OutboxEventRecord(
        id = entity.id,
        aggregateId = entity.aggregateId,
        eventType = entity.eventType,
        eventVersion = entity.eventVersion,
        correlationId = entity.correlationId,
        causationId = entity.causationId,
        payloadJson = entity.payloadJson,
        status = entity.status,
        attemptCount = entity.attemptCount,
        nextAttemptAt = entity.nextAttemptAt,
        createdAt = entity.createdAt,
        publishedAt = entity.publishedAt,
    )

    private fun toJsonDto(ability: AbilitySnapshot): AbilityJsonDto = AbilityJsonDto(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type.name,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun toDomain(dto: AbilityJsonDto): AbilitySnapshot = AbilitySnapshot(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        type = ElementType.parse(dto.type),
        power = dto.power,
        accuracy = dto.accuracy,
        description = dto.description,
    )

    private fun toJsonDto(member: TeamMemberSnapshot): TeamMemberSnapshotJsonDto = TeamMemberSnapshotJsonDto(
        slotPosition = member.slotPosition,
        ownedMonsterId = member.ownedMonsterId.toString(),
        speciesId = member.speciesId.toString(),
        speciesCode = member.speciesCode,
        speciesName = member.speciesName,
        elementType = member.elementType.name,
        imageUrl = member.imageUrl,
        level = member.level,
        initialHp = member.initialHp,
        maxHp = member.maxHp,
        attack = member.attack,
        speed = member.speed,
        abilities = member.abilities.map { toJsonDto(it) },
    )

    private fun toDomain(dto: TeamMemberSnapshotJsonDto): TeamMemberSnapshot = TeamMemberSnapshot(
        slotPosition = dto.slotPosition,
        ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = ElementType.parse(dto.elementType),
        imageUrl = dto.imageUrl,
        level = dto.level,
        initialHp = dto.initialHp,
        maxHp = dto.maxHp,
        attack = dto.attack,
        speed = dto.speed,
        abilities = dto.abilities.map { toDomain(it) },
    )

    private fun toJsonDto(opponent: OpponentSnapshot): OpponentSnapshotJsonDto = OpponentSnapshotJsonDto(
        speciesId = opponent.speciesId.toString(),
        speciesCode = opponent.speciesCode,
        speciesName = opponent.speciesName,
        elementType = opponent.elementType.name,
        description = opponent.description,
        imageUrl = opponent.imageUrl,
        level = opponent.level,
        threshold = opponent.threshold,
        maxHp = opponent.maxHp,
        attack = opponent.attack,
        speed = opponent.speed,
        abilities = opponent.abilities.map { toJsonDto(it) },
    )

    private fun toDomain(dto: OpponentSnapshotJsonDto): OpponentSnapshot = OpponentSnapshot(
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = ElementType.parse(dto.elementType),
        description = dto.description,
        imageUrl = dto.imageUrl,
        level = dto.level,
        threshold = dto.threshold,
        maxHp = dto.maxHp,
        attack = dto.attack,
        speed = dto.speed,
        abilities = dto.abilities.map { toDomain(it) },
    )

    private fun toJsonDto(action: PlayerAction): PlayerActionJsonDto = when (action) {
        is PlayerAction.Attack -> PlayerActionJsonDto(type = ActionType.ATTACK.name, abilityId = action.abilityId.toString())
        is PlayerAction.Switch -> PlayerActionJsonDto(
            type = ActionType.SWITCH.name,
            targetOwnedMonsterId = action.targetOwnedMonsterId.toString(),
        )
        is PlayerAction.Flight -> PlayerActionJsonDto(type = ActionType.FLIGHT.name)
    }

    private fun toDomain(dto: PlayerActionJsonDto): PlayerAction = when (ActionType.parse(dto.type)) {
        ActionType.ATTACK -> PlayerAction.Attack(UUID.fromString(requireNotNull(dto.abilityId)))
        ActionType.SWITCH -> PlayerAction.Switch(UUID.fromString(requireNotNull(dto.targetOwnedMonsterId)))
        ActionType.FLIGHT -> PlayerAction.Flight
    }

    private fun toJsonDto(summary: TurnSummary): TurnSummaryJsonDto = TurnSummaryJsonDto(
        sequenceNumber = summary.sequenceNumber,
        turnNumber = summary.turnNumber,
        actionType = summary.actionType.name,
        events = summary.events.map { event ->
            when (event) {
                is TurnStepEvent.MonsterSwitched -> TurnStepEventJsonDto(
                    stepType = event.stepType,
                    previousMonsterId = event.previousMonsterId.toString(),
                    newActiveMonsterId = event.newActiveMonsterId.toString(),
                    forced = event.forced,
                )
                is TurnStepEvent.AttackExecuted -> TurnStepEventJsonDto(
                    stepType = event.stepType,
                    actor = event.actor.name,
                    attackerMonsterId = event.attackerMonsterId?.toString(),
                    attackerSpeciesId = event.attackerSpeciesId.toString(),
                    abilityId = event.abilityId.toString(),
                    abilityName = event.abilityName,
                    abilityType = event.abilityType.name,
                    hit = event.hit,
                    damageDealt = event.damageDealt,
                    effectivenessMultiplier = event.effectivenessMultiplier,
                    stabApplied = event.stabApplied,
                    defenderRemainingHp = event.defenderRemainingHp,
                    defenderKnockedOut = event.defenderKnockedOut,
                )
                is TurnStepEvent.FlightResolved -> TurnStepEventJsonDto(
                    stepType = event.stepType,
                    penaltyTriggered = event.penaltyTriggered,
                    flightPenaltyMonsterId = event.flightPenaltyMonsterId?.toString(),
                )
            }
        },
        resultingStatus = summary.resultingStatus.name,
        resultingPhase = summary.resultingPhase.name,
    )

    private fun toDomain(dto: TurnSummaryJsonDto): TurnSummary = TurnSummary(
        sequenceNumber = dto.sequenceNumber,
        turnNumber = dto.turnNumber,
        actionType = ActionType.parse(dto.actionType),
        events = dto.events.map { ev ->
            when (ev.stepType) {
                "MONSTER_SWITCHED" -> TurnStepEvent.MonsterSwitched(
                    previousMonsterId = UUID.fromString(requireNotNull(ev.previousMonsterId)),
                    newActiveMonsterId = UUID.fromString(requireNotNull(ev.newActiveMonsterId)),
                    forced = requireNotNull(ev.forced),
                )
                "ATTACK_EXECUTED" -> TurnStepEvent.AttackExecuted(
                    actor = CombatSide.valueOf(requireNotNull(ev.actor)),
                    attackerMonsterId = ev.attackerMonsterId?.let(UUID::fromString),
                    attackerSpeciesId = UUID.fromString(requireNotNull(ev.attackerSpeciesId)),
                    abilityId = UUID.fromString(requireNotNull(ev.abilityId)),
                    abilityName = requireNotNull(ev.abilityName),
                    abilityType = ElementType.parse(requireNotNull(ev.abilityType)),
                    hit = requireNotNull(ev.hit),
                    damageDealt = requireNotNull(ev.damageDealt),
                    effectivenessMultiplier = requireNotNull(ev.effectivenessMultiplier),
                    stabApplied = requireNotNull(ev.stabApplied),
                    defenderRemainingHp = requireNotNull(ev.defenderRemainingHp),
                    defenderKnockedOut = requireNotNull(ev.defenderKnockedOut),
                )
                "FLIGHT_RESOLVED" -> TurnStepEvent.FlightResolved(
                    penaltyTriggered = requireNotNull(ev.penaltyTriggered),
                    flightPenaltyMonsterId = ev.flightPenaltyMonsterId?.let(UUID::fromString),
                )
                else -> error("Unknown TurnStepEvent stepType '${ev.stepType}'")
            }
        },
        resultingStatus = EncounterStatus.valueOf(dto.resultingStatus),
        resultingPhase = EncounterPhase.valueOf(dto.resultingPhase),
    )

    private fun toJsonDto(snap: ActionResultSnapshot): ActionResultSnapshotJsonDto = ActionResultSnapshotJsonDto(
        status = snap.status.name,
        phase = snap.phase.name,
        version = snap.version,
        turnNumber = snap.turnNumber,
        activeMonsterId = snap.activeMonsterId.toString(),
        flightPenaltyMonsterId = snap.flightPenaltyMonsterId?.toString(),
        teamStates = snap.teamMonsters.map {
            BattleMonsterStateJsonDto(
                slotPosition = it.slotPosition,
                ownedMonsterId = it.ownedMonsterId.toString(),
                currentHp = it.currentHp,
            )
        },
        opponentCurrentHp = snap.opponentCurrentHp,
        updatedAt = snap.updatedAt.toString(),
        completedAt = snap.completedAt?.toString(),
    )

    companion object {
        private val TEAM_SNAPSHOT_LIST_TYPE = object : TypeReference<List<TeamMemberSnapshotJsonDto>>() {}
    }
}
