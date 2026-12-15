package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.command.StartEncounterCommand
import it.uni.monstertamer.encounter.application.exception.ActiveEncounterExistsException
import it.uni.monstertamer.encounter.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.encounter.application.exception.OptionSetNotFoundException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.exception.PreviewSpeciesUnavailableException
import it.uni.monstertamer.encounter.application.exception.TeamChangedSincePreviewException
import it.uni.monstertamer.encounter.application.port.outbound.CatalogGateway
import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.application.port.outbound.EncounterOptionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.port.outbound.TeamGateway
import it.uni.monstertamer.encounter.application.port.outbound.ValidatedTeamSnapshot
import it.uni.monstertamer.encounter.application.result.EncounterResult
import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import it.uni.monstertamer.encounter.domain.policy.OpponentLevelPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class StartEncounterUseCase(
    private val optionRepository: EncounterOptionRepository,
    private val encounterRepository: EncounterRepository,
    private val teamGateway: TeamGateway,
    private val catalogGateway: CatalogGateway,
    private val coordinator: StartEncounterTransactionCoordinator,
) {
    fun execute(command: StartEncounterCommand): EncounterResult {
        val startKey = IdempotencySupport.requireKey(command.idempotencyKey)
        val fingerprint = IdempotencySupport.startFingerprint(
            playerId = command.playerId,
            optionGenerationId = command.optionGenerationId,
            selectedSpeciesId = command.selectedSpeciesId,
        )

        encounterRepository.findByPlayerIdAndStartKey(command.playerId, startKey)?.let { existing ->
            if (existing.startFingerprint != fingerprint) {
                throw IdempotencyKeyReusedException(startKey)
            }
            return EncounterResult.from(existing)
        }

        val preview = optionRepository.findById(command.optionGenerationId)
            ?: throw OptionSetNotFoundException(command.optionGenerationId)
        if (preview.playerId != command.playerId) {
            throw OwnershipViolationException(
                "Player '${command.playerId}' cannot start an encounter from option set '${preview.id}' owned by another player",
            )
        }

        encounterRepository.findActiveByPlayerId(command.playerId)?.let { active ->
            throw ActiveEncounterExistsException(active.id)
        }

        val lastCompletedEncounterId = encounterRepository.findLatestCompletedIdByPlayerId(command.playerId)
        val validatedTeam = teamGateway.fetchAndValidateActiveTeam(command.playerId, lastCompletedEncounterId)
        if (catalogGateway.findSpeciesById(preview.opponent.speciesId) == null) {
            throw PreviewSpeciesUnavailableException(preview.opponent.speciesId)
        }
        val typeEffectiveness = catalogGateway.loadTypeEffectiveness()

        return coordinator.commitStart(
            playerId = command.playerId,
            optionGenerationId = command.optionGenerationId,
            selectedSpeciesId = command.selectedSpeciesId,
            startIdempotencyKey = startKey,
            startFingerprint = fingerprint,
            validatedTeam = validatedTeam,
            typeEffectiveness = typeEffectiveness,
        )
    }
}

@ApplicationScoped
class StartEncounterTransactionCoordinator(
    private val optionRepository: EncounterOptionRepository,
    private val encounterRepository: EncounterRepository,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun commitStart(
        playerId: UUID,
        optionGenerationId: UUID,
        selectedSpeciesId: UUID?,
        startIdempotencyKey: String,
        startFingerprint: String,
        validatedTeam: ValidatedTeamSnapshot,
        typeEffectiveness: TypeEffectivenessLookup,
    ): EncounterResult {
        optionRepository.acquirePlayerLock(playerId)

        encounterRepository.findByPlayerIdAndStartKey(playerId, startIdempotencyKey)?.let { existing ->
            if (existing.startFingerprint != startFingerprint) {
                throw IdempotencyKeyReusedException(startIdempotencyKey)
            }
            return EncounterResult.from(existing)
        }

        val optionSet = optionRepository.findByIdForUpdate(optionGenerationId)
            ?: throw OptionSetNotFoundException(optionGenerationId)
        if (optionSet.playerId != playerId) {
            throw OwnershipViolationException(
                "Player '$playerId' cannot start an encounter from option set '${optionSet.id}' owned by another player",
            )
        }

        encounterRepository.findActiveByPlayerId(playerId)?.let { active ->
            throw ActiveEncounterExistsException(active.id)
        }

        val consumedOption = optionSet.markConsumed(clockPort.now())
        if (selectedSpeciesId != null && selectedSpeciesId != optionSet.opponent.speciesId) {
            throw DomainRuleException(
                code = "INVALID_OPPONENT_SELECTION",
                title = "Selected opponent does not match generated preview",
                message = "Species '$selectedSpeciesId' does not match previewed species '${optionSet.opponent.speciesId}'",
            )
        }

        val currentFingerprint = OpponentLevelPolicy.teamLevelsFingerprint(validatedTeam.members.map { it.level })
        if (currentFingerprint != optionSet.teamLevelsFingerprint) {
            throw TeamChangedSincePreviewException(
                previewFingerprint = optionSet.teamLevelsFingerprint,
                currentFingerprint = currentFingerprint,
            )
        }

        val now = clockPort.now()
        optionRepository.save(consumedOption)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = optionSet.id,
            startIdempotencyKey = startIdempotencyKey,
            startFingerprint = startFingerprint,
            teamSnapshot = validatedTeam.members,
            opponentSnapshot = optionSet.opponent,
            typeEffectiveness = typeEffectiveness,
            now = now,
        )
        val saved = encounterRepository.save(encounter)
        return EncounterResult.from(saved)
    }
}
