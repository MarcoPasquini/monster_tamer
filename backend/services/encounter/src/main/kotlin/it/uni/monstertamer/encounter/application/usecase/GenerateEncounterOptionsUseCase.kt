package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.command.GenerateEncounterOptionsCommand
import it.uni.monstertamer.encounter.application.exception.ActiveEncounterExistsException
import it.uni.monstertamer.encounter.application.exception.CatalogUnavailableException
import it.uni.monstertamer.encounter.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.encounter.application.exception.PreviewSpeciesUnavailableException
import it.uni.monstertamer.encounter.application.port.outbound.CatalogGateway
import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.application.port.outbound.EncounterOptionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterPolicySettings
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.port.outbound.RandomSource
import it.uni.monstertamer.encounter.application.port.outbound.TeamGateway
import it.uni.monstertamer.encounter.application.port.outbound.ValidatedTeamSnapshot
import it.uni.monstertamer.encounter.application.result.EncounterOptionsResult
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.OptionSetStatus
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.encounter.domain.policy.OpponentLevelPolicy
import it.uni.monstertamer.encounter.domain.policy.OpponentSelectionPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class GenerateEncounterOptionsUseCase(
    private val optionRepository: EncounterOptionRepository,
    private val encounterRepository: EncounterRepository,
    private val teamGateway: TeamGateway,
    private val catalogGateway: CatalogGateway,
    private val coordinator: GenerateOptionsTransactionCoordinator,
) {
    fun execute(command: GenerateEncounterOptionsCommand): EncounterOptionsResult {
        val normalizedKey = IdempotencySupport.normalizeOptionalKey(command.idempotencyKey)
        val fingerprint = IdempotencySupport.optionsFingerprint(command.playerId)

        if (normalizedKey != null) {
            optionRepository.findByPlayerIdAndIdempotencyKey(command.playerId, normalizedKey)?.let { existing ->
                if (existing.requestFingerprint != null && existing.requestFingerprint != fingerprint) {
                    throw IdempotencyKeyReusedException(normalizedKey)
                }
                val levels = parseLevelsFingerprint(existing.teamLevelsFingerprint)
                return EncounterOptionsResult.from(
                    optionSet = existing,
                    teamHarmonicLevel = OpponentLevelPolicy.harmonicMeanHalfUp(levels),
                )
            }
        }

        encounterRepository.findActiveByPlayerId(command.playerId)?.let { active ->
            throw ActiveEncounterExistsException(active.id)
        }

        val lastCompletedEncounterId = encounterRepository.findLatestCompletedIdByPlayerId(command.playerId)
        val validatedTeam = teamGateway.fetchAndValidateActiveTeam(command.playerId, lastCompletedEncounterId)
        val allSpecies = catalogGateway.listAllSpecies()
        if (allSpecies.isEmpty()) {
            throw CatalogUnavailableException("Monster Catalog returned zero species for encounter generation")
        }

        return coordinator.persistLockedOption(
            playerId = command.playerId,
            idempotencyKey = normalizedKey,
            requestFingerprint = fingerprint,
            validatedTeam = validatedTeam,
            allSpecies = allSpecies,
        )
    }

    companion object {
        internal fun parseLevelsFingerprint(fingerprint: String): List<Int> =
            fingerprint.split(',').map { it.trim().toInt() }
    }
}

@ApplicationScoped
class GenerateOptionsTransactionCoordinator(
    private val optionRepository: EncounterOptionRepository,
    private val encounterRepository: EncounterRepository,
    private val policySettings: EncounterPolicySettings,
    private val randomSource: RandomSource,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun persistLockedOption(
        playerId: UUID,
        idempotencyKey: String?,
        requestFingerprint: String,
        validatedTeam: ValidatedTeamSnapshot,
        allSpecies: List<SpeciesCatalogSnapshot>,
    ): EncounterOptionsResult {
        optionRepository.acquirePlayerLock(playerId)

        if (idempotencyKey != null) {
            optionRepository.findByPlayerIdAndIdempotencyKey(playerId, idempotencyKey)?.let { existing ->
                if (existing.requestFingerprint != null && existing.requestFingerprint != requestFingerprint) {
                    throw IdempotencyKeyReusedException(idempotencyKey)
                }
                val levels = GenerateEncounterOptionsUseCase.parseLevelsFingerprint(existing.teamLevelsFingerprint)
                return EncounterOptionsResult.from(
                    optionSet = existing,
                    teamHarmonicLevel = OpponentLevelPolicy.harmonicMeanHalfUp(levels),
                )
            }
        }

        encounterRepository.findActiveByPlayerId(playerId)?.let { active ->
            throw ActiveEncounterExistsException(active.id)
        }

        val teamLevels = validatedTeam.members.map { it.level }
        val currentLevelsFingerprint = OpponentLevelPolicy.teamLevelsFingerprint(teamLevels)
        val harmonicLevel = OpponentLevelPolicy.harmonicMeanHalfUp(teamLevels)
        val now = clockPort.now()

        val existingPending = optionRepository.findPendingByPlayerIdForUpdate(playerId)
        if (existingPending != null) {
            val lockedSpecies = allSpecies.firstOrNull { it.id == existingPending.lockedSpeciesId }
                ?: throw PreviewSpeciesUnavailableException(existingPending.lockedSpeciesId)
            val updatedPending = if (
                existingPending.teamLevelsFingerprint != currentLevelsFingerprint ||
                existingPending.teamVersion != validatedTeam.version
            ) {
                val recomputedOpponent = OpponentSelectionPolicy.buildOpponentSnapshot(
                    species = lockedSpecies,
                    teamLevels = teamLevels,
                    threshold = existingPending.lockedThreshold,
                )
                optionRepository.save(
                    existingPending.refreshForTeamLevels(
                        newTeamLevelsFingerprint = currentLevelsFingerprint,
                        newTeamVersion = validatedTeam.version,
                        recomputedOpponent = recomputedOpponent,
                        now = now,
                    ),
                )
            } else {
                existingPending
            }
            return EncounterOptionsResult.from(updatedPending, harmonicLevel)
        }

        val threshold = OpponentLevelPolicy.drawThreshold(
            minThreshold = policySettings.minThreshold(),
            maxThreshold = policySettings.maxThreshold(),
            randomSource = randomSource,
        )
        val selectedSpecies = OpponentSelectionPolicy.selectSpecies(allSpecies, randomSource)
        val opponentSnapshot = OpponentSelectionPolicy.buildOpponentSnapshot(
            species = selectedSpecies,
            teamLevels = teamLevels,
            threshold = threshold,
        )
        val created = EncounterOptionSet(
            id = UUID.randomUUID(),
            playerId = playerId,
            status = OptionSetStatus.PENDING,
            lockedSpeciesId = selectedSpecies.id,
            lockedThreshold = threshold,
            teamLevelsFingerprint = currentLevelsFingerprint,
            teamVersion = validatedTeam.version,
            opponent = opponentSnapshot,
            idempotencyKey = idempotencyKey,
            requestFingerprint = if (idempotencyKey != null) requestFingerprint else null,
            createdAt = now,
            updatedAt = now,
        )
        val saved = optionRepository.save(created)
        return EncounterOptionsResult.from(saved, harmonicLevel)
    }
}
