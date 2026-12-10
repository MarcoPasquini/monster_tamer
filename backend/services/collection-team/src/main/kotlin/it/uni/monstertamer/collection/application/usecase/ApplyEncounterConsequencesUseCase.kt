package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.command.ApplyEncounterConsequencesCommand
import it.uni.monstertamer.collection.application.command.BattleMonsterOutcomeInput
import it.uni.monstertamer.collection.application.command.DefeatedOpponentInput
import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.UnknownSpeciesException
import it.uni.monstertamer.collection.application.port.outbound.CatalogGateway
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.result.EncounterConsequencesResult
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.model.AcquisitionOutcome
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.DefeatOutcome
import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.model.VictoryAcquisitionDecision
import it.uni.monstertamer.collection.domain.policy.AcquisitionPolicy
import it.uni.monstertamer.collection.domain.policy.DefeatConsequencePolicy
import it.uni.monstertamer.collection.domain.policy.MonsterStatCalculator
import it.uni.monstertamer.collection.domain.policy.TeamValidationPolicy
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant
import java.util.UUID

private data class EncounterConsequencesFingerprint(
    val playerId: UUID,
    val encounterId: UUID,
    val outcome: EncounterOutcome,
    val teamMonsters: List<BattleMonsterOutcomeInput>,
    val flightPenaltyMonsterId: UUID?,
    val defeatedOpponent: DefeatedOpponentInput?,
)

@ApplicationScoped
class ApplyEncounterConsequencesUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val catalogGateway: CatalogGateway,
    private val assembler: MonsterViewAssembler,
    private val operationStore: IdempotentOperationStore,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: ApplyEncounterConsequencesCommand): EncounterConsequencesResult {
        validateCommandShape(command)

        val operationKey = command.encounterId.toString()
        val fingerprintPayload = EncounterConsequencesFingerprint(
            playerId = command.playerId,
            encounterId = command.encounterId,
            outcome = command.outcome,
            teamMonsters = command.teamMonsters,
            flightPenaltyMonsterId = command.flightPenaltyMonsterId,
            defeatedOpponent = command.defeatedOpponent,
        )

        // Short unlocked pre-read: handle obvious replay/key conflict early and collect speciesIds
        val (earlyReplay, preloadedSpeciesIds) = transactionRunner.inNewTransaction {
            operationStore.ensureIdempotencyKeyNotReusedElsewhere(
                playerId = command.playerId,
                operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                idempotencyKey = command.idempotencyKey,
                expectedOperationKey = operationKey,
            )
            val replay = operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = EncounterConsequencesResult::class.java,
            )
            if (replay != null) {
                return@inNewTransaction replay to emptySet()
            }
            val ids = ownedMonsterRepository.findByPlayerId(command.playerId)
                .map { it.speciesId }
                .toMutableSet()
            command.defeatedOpponent?.let { ids.add(it.speciesId) }
            null to ids.toSet()
        }
        if (earlyReplay != null) {
            return earlyReplay
        }

        // Resolve immutable species reference data strictly outside DB locks and transactions
        val speciesById = resolveSpeciesUnlocked(preloadedSpeciesIds, command.defeatedOpponent).toMutableMap()

        repeat(MAX_SPECIES_ATTEMPTS) { attempt ->
            try {
                return transactionRunner.inNewTransaction {
                    operationRepository.acquireLock("encounter:${command.encounterId}")
                    operationStore.ensureIdempotencyKeyNotReusedElsewhere(
                        playerId = command.playerId,
                        operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                        idempotencyKey = command.idempotencyKey,
                        expectedOperationKey = operationKey,
                    )
                    operationStore.findReplayOrCheckConflict(
                        operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                        operationKey = operationKey,
                        playerId = command.playerId,
                        requestPayload = fingerprintPayload,
                        resultType = EncounterConsequencesResult::class.java,
                    )?.let { return@inNewTransaction it }

                    operationRepository.acquireLock("player:${command.playerId}")
                    operationStore.ensureIdempotencyKeyNotReusedElsewhere(
                        playerId = command.playerId,
                        operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                        idempotencyKey = command.idempotencyKey,
                        expectedOperationKey = operationKey,
                    )
                    val now = clockPort.now()
                    val lockedMonsters = ownedMonsterRepository.findByPlayerIdForUpdate(command.playerId)
                    val initialTeam = teamRepository.findByPlayerIdForUpdate(command.playerId)

                    validateReferencedMonstersOwned(command, lockedMonsters)
                    val missingSpeciesIds = lockedMonsters.map { it.speciesId }
                        .filter { it !in speciesById }
                        .toSet()
                    if (missingSpeciesIds.isNotEmpty()) {
                        throw UnresolvedSpeciesInTransactionException(missingSpeciesIds)
                    }

                    val rosterState = applyAllChanges(command, lockedMonsters, speciesById, now)

                    val updatedTeam = persistChanges(initialTeam, rosterState, now)
                    val result = buildResult(command, rosterState, updatedTeam, speciesById)

                    operationStore.record(
                        operationId = result.operationId,
                        operationType = CollectionOperationType.ENCOUNTER_CONSEQUENCES,
                        operationKey = operationKey,
                        idempotencyKey = command.idempotencyKey,
                        playerId = command.playerId,
                        requestPayload = fingerprintPayload,
                        responseStatus = 200,
                        result = result,
                    )
                    result
                }
            } catch (missing: UnresolvedSpeciesInTransactionException) {
                if (attempt == MAX_SPECIES_ATTEMPTS - 1) {
                    throw CatalogUnavailableException(
                        "Concurrent roster updates introduced unresolved species '${missing.missingSpeciesIds.first()}'",
                        missing,
                    )
                }
                speciesById.putAll(resolveSpeciesUnlocked(missing.missingSpeciesIds, null))
            }
        }
        throw CatalogUnavailableException("Unable to resolve monster species for encounter consequences")
    }

    private fun validateCommandShape(command: ApplyEncounterConsequencesCommand) {
        if (command.teamMonsters.isEmpty() || command.teamMonsters.size > Team.MAX_TEAM_SIZE) {
            throw DomainValidationException(
                "teamMonsters must contain between 1 and ${Team.MAX_TEAM_SIZE} entries",
                "teamMonsters",
            )
        }
        if (command.teamMonsters.distinctBy { it.ownedMonsterId }.size != command.teamMonsters.size) {
            throw DomainValidationException("teamMonsters cannot contain duplicate ownedMonsterId values", "teamMonsters")
        }
        command.teamMonsters.forEach { entry ->
            if (entry.remainingHp < 0) {
                throw DomainValidationException("remainingHp cannot be negative", "teamMonsters")
            }
        }
        if (command.outcome == EncounterOutcome.VICTORY && command.defeatedOpponent == null) {
            throw DomainValidationException("defeatedOpponent is required when outcome is VICTORY", "defeatedOpponent")
        }
        if (command.outcome != EncounterOutcome.VICTORY && command.defeatedOpponent != null) {
            throw DomainValidationException("defeatedOpponent is only valid when outcome is VICTORY", "defeatedOpponent")
        }
        if (command.outcome != EncounterOutcome.FLIGHT && command.flightPenaltyMonsterId != null) {
            throw DomainValidationException(
                "flightPenaltyMonsterId is only valid when outcome is FLIGHT",
                "flightPenaltyMonsterId",
            )
        }
        if (command.flightPenaltyMonsterId != null &&
            command.teamMonsters.none { it.ownedMonsterId == command.flightPenaltyMonsterId }
        ) {
            throw DomainValidationException(
                "flightPenaltyMonsterId must reference one of the participating teamMonsters",
                "flightPenaltyMonsterId",
            )
        }
        command.defeatedOpponent?.let { opponent ->
            if (opponent.level !in MonsterStatCalculator.MIN_LEVEL..MonsterStatCalculator.MAX_LEVEL) {
                throw DomainRuleException(
                    code = "INVALID_MONSTER_LEVEL",
                    title = "Invalid defeated opponent level",
                    message = "Opponent level must be between ${MonsterStatCalculator.MIN_LEVEL} and " +
                        "${MonsterStatCalculator.MAX_LEVEL}, was ${opponent.level}",
                )
            }
        }
    }

    private fun validateReferencedMonstersOwned(
        command: ApplyEncounterConsequencesCommand,
        playerMonsters: List<OwnedMonster>,
    ) {
        val ownedById = playerMonsters.associateBy { it.id }
        val missingIds = command.teamMonsters.map { it.ownedMonsterId }.filter { it !in ownedById }
        if (missingIds.isNotEmpty()) {
            val foreign = ownedMonsterRepository.findByIds(missingIds).firstOrNull { it.playerId != command.playerId }
            if (foreign != null) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${foreign.id}'",
                )
            }
            throw DomainRuleException(
                code = TeamValidationPolicy.ERR_TEAM_MONSTER_MISSING,
                title = "Monster not found in player collection",
                message = "Owned monster '${missingIds.first()}' was not found",
            )
        }
    }

    private fun resolveSpeciesUnlocked(
        neededIds: Set<UUID>,
        defeatedOpponent: DefeatedOpponentInput?,
    ): Map<UUID, SpeciesCatalogEntry> {
        if (neededIds.isEmpty()) {
            return emptyMap()
        }
        val resolved = catalogGateway.findSpeciesByIds(neededIds)
        if (defeatedOpponent != null && defeatedOpponent.speciesId !in resolved) {
            throw UnknownSpeciesException(defeatedOpponent.speciesId)
        }
        val missingSpecies = neededIds.firstOrNull { it !in resolved }
        if (missingSpecies != null) {
            throw UnknownSpeciesException(missingSpecies)
        }
        return resolved
    }

    private fun applyAllChanges(
        command: ApplyEncounterConsequencesCommand,
        playerMonsters: List<OwnedMonster>,
        speciesById: Map<UUID, SpeciesCatalogEntry>,
        now: Instant,
    ): ConsequenceState {
        val collection = playerMonsters.associateBy { it.id }.toMutableMap()
        val modified = mutableMapOf<UUID, OwnedMonster>()
        val lostIds = mutableListOf<UUID>()
        val knockedDownIds = mutableListOf<UUID>()
        var remainingCollectionSize = collection.size

        for (outcomeEntry in command.teamMonsters) {
            val monster = collection.getValue(outcomeEntry.ownedMonsterId)
            if (monster.status == MonsterStatus.KNOCKED_DOWN) {
                throw DomainRuleException(
                    code = "MONSTER_KNOCKED_DOWN",
                    title = "Knocked-down monster cannot participate in encounter consequences",
                    message = "Monster '${monster.id}' is already knocked down",
                )
            }
            val species = speciesById.getValue(monster.speciesId)
            if (outcomeEntry.remainingHp > 0) {
                val updated = monster.applyBattleRemainingHp(outcomeEntry.remainingHp, species.baseStats, now)
                collection[updated.id] = updated
                modified[updated.id] = updated
            } else {
                when (DefeatConsequencePolicy.decideOnZeroHp(remainingCollectionSize)) {
                    DefeatOutcome.PERMANENT_LOSS -> {
                        collection.remove(monster.id)
                        modified.remove(monster.id)
                        lostIds.add(monster.id)
                        remainingCollectionSize--
                    }
                    DefeatOutcome.KNOCKDOWN -> {
                        val knocked = monster.knockDown(now)
                        collection[knocked.id] = knocked
                        modified[knocked.id] = knocked
                        knockedDownIds.add(knocked.id)
                    }
                }
            }
        }

        val flightPenaltyId = command.flightPenaltyMonsterId
        if (command.outcome == EncounterOutcome.FLIGHT && flightPenaltyId != null) {
            val penaltyTarget = collection[flightPenaltyId]
            if (penaltyTarget != null && penaltyTarget.status != MonsterStatus.KNOCKED_DOWN) {
                when (DefeatConsequencePolicy.decideOnFlightPenalty(remainingCollectionSize)) {
                    DefeatOutcome.PERMANENT_LOSS -> {
                        collection.remove(flightPenaltyId)
                        modified.remove(flightPenaltyId)
                        lostIds.add(flightPenaltyId)
                        remainingCollectionSize--
                    }
                    DefeatOutcome.KNOCKDOWN -> {
                        val knocked = penaltyTarget.knockDown(now)
                        collection[knocked.id] = knocked
                        modified[knocked.id] = knocked
                        knockedDownIds.add(knocked.id)
                    }
                }
            }
        }

        var acquisitionOutcome = AcquisitionOutcome.NONE
        var acquiredMonster: OwnedMonster? = null
        var upgradedMonsterId: UUID? = null
        var duplicateSpeciesId: UUID? = null

        val opponent = command.defeatedOpponent
        if (command.outcome == EncounterOutcome.VICTORY && opponent != null) {
            val opponentSpecies = speciesById.getValue(opponent.speciesId)
            val existingOfSpecies = collection.values.firstOrNull { it.speciesId == opponent.speciesId }
            val decision = AcquisitionPolicy.decide(existingOfSpecies, opponent.level)
            acquisitionOutcome = AcquisitionPolicy.toOutcome(decision)
            when (decision) {
                VictoryAcquisitionDecision.ACQUIRE_NEW -> {
                    val captured = OwnedMonster.createCaptured(
                        id = UUID.randomUUID(),
                        playerId = command.playerId,
                        species = opponentSpecies,
                        level = opponent.level,
                        now = now,
                    )
                    collection[captured.id] = captured
                    acquiredMonster = captured
                }
                VictoryAcquisitionDecision.UPGRADE_EXISTING -> {
                    val upgraded = existingOfSpecies!!.upgradeToEncounterLevel(
                        opponent.level,
                        opponentSpecies.baseStats,
                        now,
                    )
                    collection[upgraded.id] = upgraded
                    modified[upgraded.id] = upgraded
                    upgradedMonsterId = upgraded.id
                }
                VictoryAcquisitionDecision.DUPLICATE_BONUS_ELIGIBLE -> {
                    duplicateSpeciesId = opponent.speciesId
                }
            }
        }

        return ConsequenceState(
            finalCollection = collection,
            modifiedMonsters = modified,
            acquiredMonster = acquiredMonster,
            upgradedMonsterId = upgradedMonsterId,
            duplicateSpeciesId = duplicateSpeciesId,
            acquisitionOutcome = acquisitionOutcome,
            lostMonsterIds = lostIds,
            knockedDownIds = knockedDownIds,
        )
    }

    private fun persistChanges(
        initialTeam: Team?,
        state: ConsequenceState,
        now: Instant,
    ): Team? {
        var updatedTeam = initialTeam
        if (initialTeam != null && state.lostMonsterIds.isNotEmpty()) {
            val trimmed = initialTeam.removeMonsters(state.lostMonsterIds.toSet(), now)
            if (trimmed != initialTeam) {
                updatedTeam = teamRepository.save(trimmed)
            }
        }
        if (state.lostMonsterIds.isNotEmpty()) {
            ownedMonsterRepository.deleteByIds(state.lostMonsterIds)
        }
        val toSave = buildList {
            addAll(state.modifiedMonsters.values)
            state.acquiredMonster?.let { add(it) }
        }
        if (toSave.isNotEmpty()) {
            val savedById = ownedMonsterRepository.saveAll(toSave).associateBy { it.id }
            savedById.forEach { (id, saved) -> state.finalCollection[id] = saved }
            state.acquiredMonster?.let { acquired ->
                state.acquiredMonster = savedById[acquired.id] ?: acquired
            }
        }
        return updatedTeam
    }

    private fun buildResult(
        command: ApplyEncounterConsequencesCommand,
        state: ConsequenceState,
        team: Team?,
        speciesById: Map<UUID, SpeciesCatalogEntry>,
    ): EncounterConsequencesResult {
        fun viewFor(monster: OwnedMonster): OwnedMonsterResult =
            assembler.toResult(monster, speciesById.getValue(monster.speciesId), team)

        val knockedDownViews = state.knockedDownIds.mapNotNull { id -> state.finalCollection[id]?.let(::viewFor) }
        val updatedTeamViews = command.teamMonsters.mapNotNull { entry ->
            state.finalCollection[entry.ownedMonsterId]?.let(::viewFor)
        }
        return EncounterConsequencesResult(
            operationId = UUID.randomUUID(),
            encounterId = command.encounterId,
            playerId = command.playerId,
            outcome = command.outcome,
            acquisitionOutcome = state.acquisitionOutcome,
            acquiredMonster = state.acquiredMonster?.let(::viewFor),
            upgradedMonster = state.upgradedMonsterId?.let { id -> state.finalCollection[id]?.let(::viewFor) },
            duplicateSpeciesId = state.duplicateSpeciesId,
            lostMonsterIds = state.lostMonsterIds,
            knockedDownMonsters = knockedDownViews,
            updatedTeamMonsters = updatedTeamViews,
        )
    }

    private class ConsequenceState(
        val finalCollection: MutableMap<UUID, OwnedMonster>,
        val modifiedMonsters: MutableMap<UUID, OwnedMonster>,
        var acquiredMonster: OwnedMonster?,
        val upgradedMonsterId: UUID?,
        val duplicateSpeciesId: UUID?,
        val acquisitionOutcome: AcquisitionOutcome,
        val lostMonsterIds: List<UUID>,
        val knockedDownIds: List<UUID>,
    )

    companion object {
        private const val MAX_SPECIES_ATTEMPTS = 2
    }
}
