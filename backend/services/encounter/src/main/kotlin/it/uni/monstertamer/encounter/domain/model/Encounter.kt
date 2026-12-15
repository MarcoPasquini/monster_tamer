package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.event.DefeatedOpponentFact
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.event.TeamMonsterFinalHp
import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.exception.EncounterNotActiveException
import it.uni.monstertamer.encounter.domain.exception.EncounterVersionConflictException
import it.uni.monstertamer.encounter.domain.policy.DamageCalculator
import it.uni.monstertamer.encounter.domain.policy.DomainRandomSource
import it.uni.monstertamer.encounter.domain.policy.FlightPenaltyPolicy
import it.uni.monstertamer.encounter.domain.policy.OpponentAiPolicy
import it.uni.monstertamer.encounter.domain.policy.TurnOrderPolicy
import java.time.Instant
import java.util.UUID

data class ActionExecutionOutcome(
    val updatedEncounter: Encounter,
    val actionRecord: EncounterActionRecord,
    val completedEvent: EncounterCompleted?,
)

data class Encounter(
    val id: UUID,
    val playerId: UUID,
    val optionSetId: UUID,
    val status: EncounterStatus,
    val phase: EncounterPhase,
    val version: Long,
    val turnNumber: Int,
    val nextActionSequence: Int,
    val threshold: Int,
    val activeMonsterId: UUID,
    val flightPenaltyMonsterId: UUID?,
    val startIdempotencyKey: String,
    val startFingerprint: String,
    val teamSnapshot: List<TeamMemberSnapshot>,
    val opponentSnapshot: OpponentSnapshot,
    val teamMonsters: List<BattleMonster>,
    val knockedOutMonsterIds: List<UUID> = emptyList(),
    val opponent: OpponentBattleState,
    val typeEffectiveness: TypeEffectivenessLookup,
    val lastTurnSummary: TurnSummary?,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
) {
    init {
        if (teamSnapshot.isEmpty() || teamSnapshot.size > TeamMemberSnapshot.MAX_TEAM_SIZE) {
            throw DomainValidationException(
                "Encounter teamSnapshot must contain 1..${TeamMemberSnapshot.MAX_TEAM_SIZE} monsters",
                "teamSnapshot",
            )
        }
        if (teamMonsters.size != teamSnapshot.size) {
            throw DomainValidationException("teamMonsters size must match teamSnapshot size", "teamMonsters")
        }
        if (teamMonsters.distinctBy { it.ownedMonsterId }.size != teamMonsters.size) {
            throw DomainValidationException("teamMonsters must have distinct ownedMonsterIds", "teamMonsters")
        }
        if (teamMonsters.none { it.ownedMonsterId == activeMonsterId }) {
            throw DomainValidationException("activeMonsterId must belong to teamMonsters", "activeMonsterId")
        }
        if (version < INITIAL_VERSION) {
            throw DomainValidationException("Encounter version must be >= $INITIAL_VERSION", "version")
        }
        if (turnNumber < INITIAL_TURN) {
            throw DomainValidationException("Encounter turnNumber must be >= $INITIAL_TURN", "turnNumber")
        }
        if (nextActionSequence < 1) {
            throw DomainValidationException("nextActionSequence must be >= 1", "nextActionSequence")
        }
        if (status == EncounterStatus.ACTIVE && phase == EncounterPhase.COMPLETED) {
            throw DomainValidationException("Active encounter cannot have COMPLETED phase", "phase")
        }
        if (status.terminal && phase != EncounterPhase.COMPLETED) {
            throw DomainValidationException("Terminal encounter must have COMPLETED phase", "phase")
        }
        if (status.terminal && completedAt == null) {
            throw DomainValidationException("Terminal encounter must define completedAt", "completedAt")
        }
        validateKnockedOutOrder()
    }

    val activeMonster: BattleMonster
        get() = teamMonsters.first { it.ownedMonsterId == activeMonsterId }

    fun executeAction(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        expectedVersion: Long,
        action: PlayerAction,
        flightPenaltyChancePercent: Int,
        randomSource: DomainRandomSource,
        now: Instant,
    ): ActionExecutionOutcome {
        if (status != EncounterStatus.ACTIVE) {
            throw EncounterNotActiveException("Encounter '$id' is already completed with status $status")
        }
        if (expectedVersion != version) {
            throw EncounterVersionConflictException(expectedVersion = expectedVersion, actualVersion = version)
        }

        return when (phase) {
            EncounterPhase.AWAITING_FORCED_SWITCH -> executeForcedSwitch(
                actionRecordId = actionRecordId,
                commandId = commandId,
                idempotencyKey = idempotencyKey,
                requestFingerprint = requestFingerprint,
                action = action,
                now = now,
            )
            EncounterPhase.AWAITING_ACTION -> when (action) {
                is PlayerAction.Attack -> executeAttackTurn(
                    actionRecordId = actionRecordId,
                    commandId = commandId,
                    idempotencyKey = idempotencyKey,
                    requestFingerprint = requestFingerprint,
                    action = action,
                    randomSource = randomSource,
                    now = now,
                )
                is PlayerAction.Switch -> executeVoluntarySwitchTurn(
                    actionRecordId = actionRecordId,
                    commandId = commandId,
                    idempotencyKey = idempotencyKey,
                    requestFingerprint = requestFingerprint,
                    action = action,
                    randomSource = randomSource,
                    now = now,
                )
                is PlayerAction.Flight -> executeFlightTurn(
                    actionRecordId = actionRecordId,
                    commandId = commandId,
                    idempotencyKey = idempotencyKey,
                    requestFingerprint = requestFingerprint,
                    flightPenaltyChancePercent = flightPenaltyChancePercent,
                    randomSource = randomSource,
                    now = now,
                )
            }
            EncounterPhase.COMPLETED -> throw EncounterNotActiveException("Encounter '$id' is already completed")
        }
    }

    private fun executeForcedSwitch(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        action: PlayerAction,
        now: Instant,
    ): ActionExecutionOutcome {
        if (action !is PlayerAction.Switch) {
            throw DomainRuleException(
                code = ERR_INVALID_ENCOUNTER_ACTION,
                title = "Forced switch required",
                message = "Your active monster is knocked out; choose a living replacement monster to continue",
            )
        }
        val replacement = validateSwitchTarget(action.targetOwnedMonsterId)
        val events = listOf(
            TurnStepEvent.MonsterSwitched(
                previousMonsterId = activeMonsterId,
                newActiveMonsterId = replacement.ownedMonsterId,
                forced = true,
            ),
        )
        val summary = TurnSummary(
            sequenceNumber = nextActionSequence,
            turnNumber = turnNumber,
            actionType = ActionType.SWITCH,
            events = events,
            resultingStatus = EncounterStatus.ACTIVE,
            resultingPhase = EncounterPhase.AWAITING_ACTION,
        )
        val updated = copy(
            phase = EncounterPhase.AWAITING_ACTION,
            version = version + 1L,
            turnNumber = turnNumber + 1,
            nextActionSequence = nextActionSequence + 1,
            activeMonsterId = replacement.ownedMonsterId,
            lastTurnSummary = summary,
            updatedAt = now,
        )
        return ActionExecutionOutcome(
            updatedEncounter = updated,
            actionRecord = updated.buildActionRecord(
                actionRecordId,
                commandId,
                idempotencyKey,
                requestFingerprint,
                action,
                summary,
                sequenceNumber = nextActionSequence,
                now = now,
            ),
            completedEvent = null,
        )
    }

    private fun executeAttackTurn(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        action: PlayerAction.Attack,
        randomSource: DomainRandomSource,
        now: Instant,
    ): ActionExecutionOutcome {
        val currentPlayer = activeMonster
        if (!currentPlayer.alive) {
            throw DomainRuleException(
                code = ERR_INVALID_ENCOUNTER_ACTION,
                title = "Active monster cannot attack",
                message = "Active monster has 0 HP and cannot execute an attack",
            )
        }
        val playerAbility = currentPlayer.abilities.firstOrNull { it.id == action.abilityId }
            ?: throw DomainRuleException(
                code = ERR_INVALID_ENCOUNTER_ACTION,
                title = "Ability not available",
                message = "Ability '${action.abilityId}' does not belong to active monster '${currentPlayer.ownedMonsterId}'",
            )
        val opponentAbility = OpponentAiPolicy.chooseAbility(opponent.snapshot.abilities, randomSource)
        val firstActor = TurnOrderPolicy.determineFirstActor(currentPlayer.speed, opponent.snapshot.speed)

        var workingTeam = teamMonsters
        var workingOpponent = opponent
        val events = mutableListOf<TurnStepEvent>()

        if (firstActor == CombatSide.PLAYER) {
            workingOpponent = performPlayerStrike(currentPlayer, playerAbility, workingOpponent, randomSource, events)
            if (workingOpponent.alive) {
                workingTeam = performOpponentStrike(
                    workingOpponent,
                    opponentAbility,
                    activeMonsterId,
                    workingTeam,
                    randomSource,
                    events,
                )
            }
        } else {
            workingTeam = performOpponentStrike(
                workingOpponent,
                opponentAbility,
                activeMonsterId,
                workingTeam,
                randomSource,
                events,
            )
            val updatedActive = workingTeam.first { it.ownedMonsterId == activeMonsterId }
            if (updatedActive.alive) {
                workingOpponent = performPlayerStrike(updatedActive, playerAbility, workingOpponent, randomSource, events)
            }
        }

        return finalizeCombatResolution(
            actionRecordId = actionRecordId,
            commandId = commandId,
            idempotencyKey = idempotencyKey,
            requestFingerprint = requestFingerprint,
            action = action,
            newActiveMonsterId = activeMonsterId,
            workingTeam = workingTeam,
            workingOpponent = workingOpponent,
            events = events,
            now = now,
        )
    }

    private fun executeVoluntarySwitchTurn(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        action: PlayerAction.Switch,
        randomSource: DomainRandomSource,
        now: Instant,
    ): ActionExecutionOutcome {
        val replacement = validateSwitchTarget(action.targetOwnedMonsterId)
        val events = mutableListOf<TurnStepEvent>(
            TurnStepEvent.MonsterSwitched(
                previousMonsterId = activeMonsterId,
                newActiveMonsterId = replacement.ownedMonsterId,
                forced = false,
            ),
        )
        val opponentAbility = OpponentAiPolicy.chooseAbility(opponent.snapshot.abilities, randomSource)
        val workingTeam = performOpponentStrike(
            opponentState = opponent,
            opponentAbility = opponentAbility,
            targetMonsterId = replacement.ownedMonsterId,
            currentTeam = teamMonsters,
            randomSource = randomSource,
            events = events,
        )

        return finalizeCombatResolution(
            actionRecordId = actionRecordId,
            commandId = commandId,
            idempotencyKey = idempotencyKey,
            requestFingerprint = requestFingerprint,
            action = action,
            newActiveMonsterId = replacement.ownedMonsterId,
            workingTeam = workingTeam,
            workingOpponent = opponent,
            events = events,
            now = now,
        )
    }

    private fun executeFlightTurn(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        flightPenaltyChancePercent: Int,
        randomSource: DomainRandomSource,
        now: Instant,
    ): ActionExecutionOutcome {
        val livingOrderedIds = teamMonsters
            .sortedBy { it.slotPosition }
            .filter { it.alive }
            .map { it.ownedMonsterId }
        val resolution = FlightPenaltyPolicy.resolve(
            orderedLivingTeamMonsterIds = livingOrderedIds,
            penaltyChancePercent = flightPenaltyChancePercent,
            randomSource = randomSource,
        )
        val events = listOf(
            TurnStepEvent.FlightResolved(
                penaltyTriggered = resolution.penaltyTriggered,
                flightPenaltyMonsterId = resolution.flightPenaltyMonsterId,
            ),
        )
        val summary = TurnSummary(
            sequenceNumber = nextActionSequence,
            turnNumber = turnNumber,
            actionType = ActionType.FLIGHT,
            events = events,
            resultingStatus = EncounterStatus.FLIGHT,
            resultingPhase = EncounterPhase.COMPLETED,
        )
        val updatedTeamMonsters = if (resolution.flightPenaltyMonsterId != null) {
            teamMonsters.map { member ->
                if (member.ownedMonsterId == resolution.flightPenaltyMonsterId) {
                    member.takeDamage(member.currentHp)
                } else {
                    member
                }
            }
        } else {
            teamMonsters
        }
        val updated = copy(
            status = EncounterStatus.FLIGHT,
            phase = EncounterPhase.COMPLETED,
            version = version + 1L,
            nextActionSequence = nextActionSequence + 1,
            flightPenaltyMonsterId = resolution.flightPenaltyMonsterId,
            teamMonsters = updatedTeamMonsters,
            lastTurnSummary = summary,
            updatedAt = now,
            completedAt = now,
        )
        return ActionExecutionOutcome(
            updatedEncounter = updated,
            actionRecord = updated.buildActionRecord(
                actionRecordId,
                commandId,
                idempotencyKey,
                requestFingerprint,
                PlayerAction.Flight,
                summary,
                sequenceNumber = nextActionSequence,
                now = now,
            ),
            completedEvent = updated.toCompletedEvent(now),
        )
    }

    private fun performPlayerStrike(
        attacker: BattleMonster,
        ability: AbilitySnapshot,
        currentOpponent: OpponentBattleState,
        randomSource: DomainRandomSource,
        events: MutableList<TurnStepEvent>,
    ): OpponentBattleState {
        val dmg = DamageCalculator.calculate(
            attackerAttack = attacker.attack,
            attackerType = attacker.elementType,
            defenderType = currentOpponent.snapshot.elementType,
            ability = ability,
            typeEffectiveness = typeEffectiveness,
            randomSource = randomSource,
        )
        val updatedOpponent = currentOpponent.takeDamage(dmg.damage)
        events.add(
            TurnStepEvent.AttackExecuted(
                actor = CombatSide.PLAYER,
                attackerMonsterId = attacker.ownedMonsterId,
                attackerSpeciesId = attacker.speciesId,
                abilityId = ability.id,
                abilityName = ability.name,
                abilityType = ability.type,
                hit = dmg.hit,
                damageDealt = dmg.damage,
                effectivenessMultiplier = dmg.effectivenessMultiplier,
                stabApplied = dmg.stabApplied,
                defenderRemainingHp = updatedOpponent.currentHp,
                defenderKnockedOut = !updatedOpponent.alive,
            ),
        )
        return updatedOpponent
    }

    private fun performOpponentStrike(
        opponentState: OpponentBattleState,
        opponentAbility: AbilitySnapshot,
        targetMonsterId: UUID,
        currentTeam: List<BattleMonster>,
        randomSource: DomainRandomSource,
        events: MutableList<TurnStepEvent>,
    ): List<BattleMonster> {
        val target = currentTeam.first { it.ownedMonsterId == targetMonsterId }
        val dmg = DamageCalculator.calculate(
            attackerAttack = opponentState.snapshot.attack,
            attackerType = opponentState.snapshot.elementType,
            defenderType = target.elementType,
            ability = opponentAbility,
            typeEffectiveness = typeEffectiveness,
            randomSource = randomSource,
        )
        val damagedTarget = target.takeDamage(dmg.damage)
        events.add(
            TurnStepEvent.AttackExecuted(
                actor = CombatSide.OPPONENT,
                attackerMonsterId = null,
                attackerSpeciesId = opponentState.snapshot.speciesId,
                abilityId = opponentAbility.id,
                abilityName = opponentAbility.name,
                abilityType = opponentAbility.type,
                hit = dmg.hit,
                damageDealt = dmg.damage,
                effectivenessMultiplier = dmg.effectivenessMultiplier,
                stabApplied = dmg.stabApplied,
                defenderRemainingHp = damagedTarget.currentHp,
                defenderKnockedOut = !damagedTarget.alive,
            ),
        )
        return currentTeam.map { member ->
            if (member.ownedMonsterId == targetMonsterId) damagedTarget else member
        }
    }

    private fun finalizeCombatResolution(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        action: PlayerAction,
        newActiveMonsterId: UUID,
        workingTeam: List<BattleMonster>,
        workingOpponent: OpponentBattleState,
        events: List<TurnStepEvent>,
        now: Instant,
    ): ActionExecutionOutcome {
        val activeAfter = workingTeam.first { it.ownedMonsterId == newActiveMonsterId }
        val anyLivingOnTeam = workingTeam.any { it.alive }

        val (newStatus, newPhase, nextTurnNumber) = when {
            !workingOpponent.alive -> Triple(EncounterStatus.VICTORY, EncounterPhase.COMPLETED, turnNumber)
            !anyLivingOnTeam -> Triple(EncounterStatus.DEFEAT, EncounterPhase.COMPLETED, turnNumber)
            !activeAfter.alive -> Triple(EncounterStatus.ACTIVE, EncounterPhase.AWAITING_FORCED_SWITCH, turnNumber)
            else -> Triple(EncounterStatus.ACTIVE, EncounterPhase.AWAITING_ACTION, turnNumber + 1)
        }

        val summary = TurnSummary(
            sequenceNumber = nextActionSequence,
            turnNumber = turnNumber,
            actionType = action.type,
            events = events,
            resultingStatus = newStatus,
            resultingPhase = newPhase,
        )
        val newlyKnockedOut = workingTeam
            .filter { after -> !after.alive && teamMonsters.first { it.ownedMonsterId == after.ownedMonsterId }.alive }
            .map { it.ownedMonsterId }
            .filter { it !in knockedOutMonsterIds }
        val updatedKnockedOutMonsterIds = knockedOutMonsterIds + newlyKnockedOut
        val terminal = newStatus.terminal
        val updated = copy(
            status = newStatus,
            phase = newPhase,
            version = version + 1L,
            turnNumber = nextTurnNumber,
            nextActionSequence = nextActionSequence + 1,
            activeMonsterId = newActiveMonsterId,
            teamMonsters = workingTeam,
            knockedOutMonsterIds = updatedKnockedOutMonsterIds,
            opponent = workingOpponent,
            lastTurnSummary = summary,
            updatedAt = now,
            completedAt = if (terminal) now else null,
        )
        return ActionExecutionOutcome(
            updatedEncounter = updated,
            actionRecord = updated.buildActionRecord(
                actionRecordId,
                commandId,
                idempotencyKey,
                requestFingerprint,
                action,
                summary,
                sequenceNumber = nextActionSequence,
                now = now,
            ),
            completedEvent = if (terminal) updated.toCompletedEvent(now) else null,
        )
    }

    private fun validateSwitchTarget(targetOwnedMonsterId: UUID): BattleMonster {
        if (targetOwnedMonsterId == activeMonsterId) {
            throw DomainRuleException(
                code = ERR_CANNOT_SWITCH_TO_ACTIVE,
                title = "Invalid monster switch",
                message = "Monster '$targetOwnedMonsterId' is already active on the battlefield",
            )
        }
        val candidate = teamMonsters.firstOrNull { it.ownedMonsterId == targetOwnedMonsterId }
            ?: throw DomainRuleException(
                code = ERR_INVALID_ENCOUNTER_ACTION,
                title = "Invalid monster switch",
                message = "Monster '$targetOwnedMonsterId' is not part of this encounter's team",
            )
        if (!candidate.alive) {
            throw DomainRuleException(
                code = ERR_CANNOT_SWITCH_TO_EXHAUSTED,
                title = "Invalid monster switch",
                message = "Monster '$targetOwnedMonsterId' has 0 HP and cannot enter combat",
            )
        }
        return candidate
    }

    private fun buildActionRecord(
        actionRecordId: UUID,
        commandId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        action: PlayerAction,
        summary: TurnSummary,
        sequenceNumber: Int,
        now: Instant,
    ): EncounterActionRecord = EncounterActionRecord(
        id = actionRecordId,
        encounterId = id,
        sequenceNumber = sequenceNumber,
        commandId = commandId,
        idempotencyKey = idempotencyKey,
        requestFingerprint = requestFingerprint,
        action = action,
        summary = summary,
        stateAfterAction = ActionResultSnapshot(
            status = status,
            phase = phase,
            version = version,
            turnNumber = turnNumber,
            activeMonsterId = activeMonsterId,
            flightPenaltyMonsterId = flightPenaltyMonsterId,
            teamMonsters = teamMonsters.sortedBy { it.slotPosition },
            opponentCurrentHp = opponent.currentHp,
            updatedAt = updatedAt,
            completedAt = completedAt,
        ),
        createdAt = now,
    )

    private fun toCompletedEvent(completedTime: Instant): EncounterCompleted = EncounterCompleted(
        encounterId = id,
        playerId = playerId,
        outcome = status,
        completedAt = completedTime,
        totalTurns = turnNumber,
        threshold = threshold,
        teamMonsters = teamMonsters
            .sortedBy { it.slotPosition }
            .map { TeamMonsterFinalHp(ownedMonsterId = it.ownedMonsterId, remainingHp = it.currentHp) },
        knockedOutOrder = knockedOutMonsterIds,
        flightPenaltyMonsterId = flightPenaltyMonsterId,
        defeatedOpponent = if (status == EncounterStatus.VICTORY) {
            DefeatedOpponentFact(
                speciesId = opponentSnapshot.speciesId,
                level = opponentSnapshot.level,
            )
        } else {
            null
        },
        teamSnapshot = teamSnapshot.sortedBy { it.slotPosition },
        opponentSnapshot = opponentSnapshot,
    )

    private fun validateKnockedOutOrder() {
        if (knockedOutMonsterIds.distinct().size != knockedOutMonsterIds.size) {
            throw DomainValidationException(
                "knockedOutMonsterIds must not contain duplicate ownedMonsterIds",
                "knockedOutMonsterIds",
            )
        }
        val teamById = teamMonsters.associateBy { it.ownedMonsterId }
        for (monsterId in knockedOutMonsterIds) {
            val member = teamById[monsterId]
                ?: throw DomainValidationException(
                    "knockedOutMonsterIds must only reference monsters in teamMonsters",
                    "knockedOutMonsterIds",
                )
            if (member.alive) {
                throw DomainValidationException(
                    "knockedOutMonsterIds cannot reference living monster '$monsterId'",
                    "knockedOutMonsterIds",
                )
            }
        }
    }

    companion object {
        const val INITIAL_VERSION = 1L
        const val INITIAL_TURN = 1
        const val ERR_INVALID_ENCOUNTER_ACTION = "INVALID_ENCOUNTER_ACTION"
        const val ERR_CANNOT_SWITCH_TO_ACTIVE = "CANNOT_SWITCH_TO_ACTIVE_MONSTER"
        const val ERR_CANNOT_SWITCH_TO_EXHAUSTED = "CANNOT_SWITCH_TO_EXHAUSTED_MONSTER"

        fun start(
            id: UUID,
            playerId: UUID,
            optionSetId: UUID,
            startIdempotencyKey: String,
            startFingerprint: String,
            teamSnapshot: List<TeamMemberSnapshot>,
            opponentSnapshot: OpponentSnapshot,
            typeEffectiveness: TypeEffectivenessLookup,
            now: Instant,
        ): Encounter {
            val orderedTeam = teamSnapshot.sortedBy { it.slotPosition }
            val battleTeam = orderedTeam.map { BattleMonster.fromSnapshot(it) }
            val leadMonster = battleTeam.firstOrNull { it.alive }
                ?: throw DomainRuleException(
                    code = "TEAM_MONSTER_INELIGIBLE",
                    title = "Team has no living monsters",
                    message = "At least one living monster is required to start an encounter",
                )
            return Encounter(
                id = id,
                playerId = playerId,
                optionSetId = optionSetId,
                status = EncounterStatus.ACTIVE,
                phase = EncounterPhase.AWAITING_ACTION,
                version = INITIAL_VERSION,
                turnNumber = INITIAL_TURN,
                nextActionSequence = 1,
                threshold = opponentSnapshot.threshold,
                activeMonsterId = leadMonster.ownedMonsterId,
                flightPenaltyMonsterId = null,
                startIdempotencyKey = startIdempotencyKey,
                startFingerprint = startFingerprint,
                teamSnapshot = orderedTeam,
                opponentSnapshot = opponentSnapshot,
                teamMonsters = battleTeam,
                opponent = OpponentBattleState(snapshot = opponentSnapshot, currentHp = opponentSnapshot.maxHp),
                typeEffectiveness = typeEffectiveness,
                lastTurnSummary = null,
                startedAt = now,
                updatedAt = now,
                completedAt = null,
            )
        }
    }
}
