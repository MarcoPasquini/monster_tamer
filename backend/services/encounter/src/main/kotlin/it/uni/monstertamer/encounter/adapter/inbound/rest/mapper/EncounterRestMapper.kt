package it.uni.monstertamer.encounter.adapter.inbound.rest.mapper

import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.AbilitySnapshotResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ActiveEncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.BattleMonsterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionLogResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterOptionsResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ExecuteActionRequest
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ImmediateOutcomeResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.OpponentBattleResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.OpponentOptionResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.RecordedActionItemResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.StartEncounterRequest
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.TurnStepEventResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.TurnSummaryResponse
import it.uni.monstertamer.encounter.application.command.ExecuteEncounterActionCommand
import it.uni.monstertamer.encounter.application.command.StartEncounterCommand
import it.uni.monstertamer.encounter.application.result.ActiveEncounterResult
import it.uni.monstertamer.encounter.application.result.EncounterActionLogResult
import it.uni.monstertamer.encounter.application.result.EncounterOptionsResult
import it.uni.monstertamer.encounter.application.result.EncounterResult
import it.uni.monstertamer.encounter.application.result.ExecuteEncounterActionResult
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.ActionType
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.PlayerAction
import it.uni.monstertamer.encounter.domain.model.TurnStepEvent
import it.uni.monstertamer.encounter.domain.model.TurnSummary
import jakarta.ws.rs.NotAuthorizedException
import org.eclipse.microprofile.jwt.JsonWebToken
import java.util.UUID

object EncounterRestMapper {
    fun authenticatedPlayerId(jwt: JsonWebToken): UUID {
        val rawSub = jwt.subject?.trim()
        if (rawSub.isNullOrEmpty()) {
            throw NotAuthorizedException("Bearer")
        }
        return try {
            UUID.fromString(rawSub)
        } catch (exception: IllegalArgumentException) {
            throw NotAuthorizedException("Bearer", exception)
        }
    }

    fun parseUuid(raw: String?, field: String): UUID {
        val value = raw?.trim()
        if (value.isNullOrEmpty()) {
            throw DomainValidationException("$field is required", field)
        }
        return try {
            UUID.fromString(value)
        } catch (exception: IllegalArgumentException) {
            throw DomainValidationException("$field must be a valid UUID", field)
        }
    }

    fun toStartCommand(
        playerId: UUID,
        idempotencyKey: String?,
        request: StartEncounterRequest?,
    ): StartEncounterCommand {
        if (request == null) {
            throw DomainValidationException("Request body is required", "body")
        }
        val optionSetId = parseUuid(request.optionGenerationId, "optionGenerationId")
        val selectedSpeciesId = request.selectedSpeciesId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            parseUuid(it, "selectedSpeciesId")
        }
        return StartEncounterCommand(
            playerId = playerId,
            idempotencyKey = idempotencyKey,
            optionGenerationId = optionSetId,
            selectedSpeciesId = selectedSpeciesId,
        )
    }

    fun toExecuteActionCommand(
        playerId: UUID,
        encounterIdRaw: String,
        idempotencyKey: String?,
        request: ExecuteActionRequest?,
    ): ExecuteEncounterActionCommand {
        if (request == null) {
            throw DomainValidationException("Request body is required", "body")
        }
        val encounterId = parseUuid(encounterIdRaw, "encounterId")
        val commandId = parseUuid(request.commandId, "commandId")
        val expectedVersion = request.expectedVersion
            ?: throw DomainValidationException("expectedVersion is required", "expectedVersion")
        if (expectedVersion < 1L) {
            throw DomainValidationException("expectedVersion must be >= 1", "expectedVersion")
        }
        val actionType = ActionType.parse(request.type.orEmpty(), "type")
        val action = when (actionType) {
            ActionType.ATTACK -> {
                if (!request.targetOwnedMonsterId.isNullOrBlank()) {
                    throw DomainValidationException(
                        "targetOwnedMonsterId is not allowed for ATTACK actions",
                        "targetOwnedMonsterId",
                    )
                }
                PlayerAction.Attack(parseUuid(request.abilityId, "abilityId"))
            }
            ActionType.SWITCH -> {
                if (!request.abilityId.isNullOrBlank()) {
                    throw DomainValidationException(
                        "abilityId is not allowed for SWITCH actions",
                        "abilityId",
                    )
                }
                PlayerAction.Switch(parseUuid(request.targetOwnedMonsterId, "targetOwnedMonsterId"))
            }
            ActionType.FLIGHT -> {
                if (!request.abilityId.isNullOrBlank() || !request.targetOwnedMonsterId.isNullOrBlank()) {
                    throw DomainValidationException(
                        "FLIGHT actions do not accept abilityId or targetOwnedMonsterId",
                        "type",
                    )
                }
                PlayerAction.Flight
            }
        }
        return ExecuteEncounterActionCommand(
            playerId = playerId,
            encounterId = encounterId,
            idempotencyKey = idempotencyKey,
            commandId = commandId,
            expectedVersion = expectedVersion,
            action = action,
        )
    }

    fun toResponse(result: EncounterOptionsResult): EncounterOptionsResponse = EncounterOptionsResponse(
        optionGenerationId = result.optionGenerationId.toString(),
        playerId = result.playerId.toString(),
        teamVersion = result.teamVersion,
        teamHarmonicLevel = result.teamHarmonicLevel,
        options = result.options.map(::toOptionResponse),
        createdAt = result.createdAt,
        updatedAt = result.updatedAt,
    )

    fun toResponse(result: EncounterResult): EncounterResponse = EncounterResponse(
        encounterId = result.encounterId.toString(),
        playerId = result.playerId.toString(),
        optionGenerationId = result.optionGenerationId.toString(),
        status = result.status.name,
        phase = result.phase.name,
        version = result.version,
        turnNumber = result.turnNumber,
        threshold = result.threshold,
        activeMonsterId = result.activeMonsterId.toString(),
        flightPenaltyMonsterId = result.flightPenaltyMonsterId?.toString(),
        teamMonsters = result.teamMonsters.map { monster ->
            BattleMonsterResponse(
                slotPosition = monster.slotPosition,
                ownedMonsterId = monster.ownedMonsterId.toString(),
                speciesId = monster.speciesId.toString(),
                speciesCode = monster.speciesCode,
                speciesName = monster.speciesName,
                elementType = monster.elementType.name,
                imageUrl = monster.imageUrl,
                level = monster.level,
                currentHp = monster.currentHp,
                maxHp = monster.maxHp,
                attack = monster.attack,
                speed = monster.speed,
                alive = monster.alive,
                active = monster.ownedMonsterId == result.activeMonsterId,
                abilities = monster.abilities.map(::toAbilityResponse),
            )
        },
        opponent = OpponentBattleResponse(
            speciesId = result.opponent.snapshot.speciesId.toString(),
            speciesCode = result.opponent.snapshot.speciesCode,
            speciesName = result.opponent.snapshot.speciesName,
            elementType = result.opponent.snapshot.elementType.name,
            description = result.opponent.snapshot.description,
            imageUrl = result.opponent.snapshot.imageUrl,
            level = result.opponent.snapshot.level,
            threshold = result.opponent.snapshot.threshold,
            currentHp = result.opponent.currentHp,
            maxHp = result.opponent.snapshot.maxHp,
            attack = result.opponent.snapshot.attack,
            speed = result.opponent.snapshot.speed,
            alive = result.opponent.alive,
            abilities = result.opponent.snapshot.abilities.map(::toAbilityResponse),
        ),
        lastTurnSummary = result.lastTurnSummary?.let(::toSummaryResponse),
        immediateResult = result.immediateResult?.let {
            ImmediateOutcomeResponse(
                outcome = it.outcome.name,
                completedAt = it.completedAt,
                totalTurns = it.totalTurns,
                threshold = it.threshold,
                flightPenaltyMonsterId = it.flightPenaltyMonsterId?.toString(),
                settlementQueued = it.settlementQueued,
            )
        },
        startedAt = result.startedAt,
        updatedAt = result.updatedAt,
        completedAt = result.completedAt,
    )

    fun toResponse(result: ActiveEncounterResult): ActiveEncounterResponse = ActiveEncounterResponse(
        active = result.active,
        encounter = result.encounter?.let(::toResponse),
    )

    fun toResponse(result: ExecuteEncounterActionResult): EncounterActionResponse = EncounterActionResponse(
        commandId = result.commandId.toString(),
        sequenceNumber = result.sequenceNumber,
        actionAppliedAt = result.actionAppliedAt,
        turnSummary = toSummaryResponse(result.turnSummary),
        encounter = toResponse(result.encounter),
    )

    fun toResponse(result: EncounterActionLogResult): EncounterActionLogResponse = EncounterActionLogResponse(
        encounterId = result.encounterId.toString(),
        actions = result.actions.map { rec ->
            val abilityId = (rec.action as? PlayerAction.Attack)?.abilityId?.toString()
            val targetMonsterId = (rec.action as? PlayerAction.Switch)?.targetOwnedMonsterId?.toString()
            RecordedActionItemResponse(
                sequenceNumber = rec.sequenceNumber,
                commandId = rec.commandId.toString(),
                actionType = rec.action.type.name,
                abilityId = abilityId,
                targetOwnedMonsterId = targetMonsterId,
                turnSummary = toSummaryResponse(rec.summary),
                createdAt = rec.createdAt,
            )
        },
    )

    private fun toOptionResponse(option: OpponentSnapshot): OpponentOptionResponse = OpponentOptionResponse(
        speciesId = option.speciesId.toString(),
        speciesCode = option.speciesCode,
        speciesName = option.speciesName,
        elementType = option.elementType.name,
        description = option.description,
        imageUrl = option.imageUrl,
        level = option.level,
        threshold = option.threshold,
        maxHp = option.maxHp,
        attack = option.attack,
        speed = option.speed,
        abilities = option.abilities.map(::toAbilityResponse),
    )

    private fun toAbilityResponse(ability: AbilitySnapshot): AbilitySnapshotResponse = AbilitySnapshotResponse(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type.name,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun toSummaryResponse(summary: TurnSummary): TurnSummaryResponse = TurnSummaryResponse(
        sequenceNumber = summary.sequenceNumber,
        turnNumber = summary.turnNumber,
        actionType = summary.actionType.name,
        events = summary.events.map(::toStepEventResponse),
        resultingStatus = summary.resultingStatus.name,
        resultingPhase = summary.resultingPhase.name,
    )

    private fun toStepEventResponse(event: TurnStepEvent): TurnStepEventResponse = when (event) {
        is TurnStepEvent.MonsterSwitched -> TurnStepEventResponse(
            stepType = event.stepType,
            previousMonsterId = event.previousMonsterId.toString(),
            newActiveMonsterId = event.newActiveMonsterId.toString(),
            forced = event.forced,
        )
        is TurnStepEvent.AttackExecuted -> TurnStepEventResponse(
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
        is TurnStepEvent.FlightResolved -> TurnStepEventResponse(
            stepType = event.stepType,
            penaltyTriggered = event.penaltyTriggered,
            flightPenaltyMonsterId = event.flightPenaltyMonsterId?.toString(),
        )
    }
}
