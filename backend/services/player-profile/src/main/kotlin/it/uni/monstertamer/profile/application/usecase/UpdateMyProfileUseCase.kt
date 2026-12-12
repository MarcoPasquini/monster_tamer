package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.command.UpdateMyProfileCommand
import it.uni.monstertamer.profile.application.exception.ProfileVersionConflictException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.result.PlayerProfileResult
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import it.uni.monstertamer.profile.domain.model.DisplayName
import it.uni.monstertamer.profile.domain.model.PatchValue
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.PlayerTimezone
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class UpdateMyProfileUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val avatarRepository: AvatarRepository,
    private val factionRepository: FactionRepository,
    private val gameInitializationRepository: GameInitializationRepository,
    private val playerLockPort: PlayerLockPort,
    private val clockPort: ClockPort,
    private val assembler: ProfileViewAssembler,
) {
    @Transactional
    fun execute(command: UpdateMyProfileCommand): PlayerProfileResult {
        val allAbsent = command.displayName is PatchValue.Absent &&
            command.avatarId is PatchValue.Absent &&
            command.factionId is PatchValue.Absent &&
            command.timezone is PatchValue.Absent
        if (allAbsent) {
            throw DomainValidationException("At least one profile field must be provided")
        }
        if (command.expectedVersion != null && command.expectedVersion < 0L) {
            throw DomainValidationException("expectedVersion must be non-negative", "expectedVersion")
        }

        val displayNamePatch: PatchValue<DisplayName> = when (val raw = command.displayName) {
            PatchValue.Absent -> PatchValue.Absent
            is PatchValue.Present -> PatchValue.Present(DisplayName.parse(raw.value, "displayName"))
        }

        val avatarIdPatch: PatchValue<UUID?> = when (val raw = command.avatarId) {
            PatchValue.Absent -> PatchValue.Absent
            is PatchValue.Present -> {
                if (raw.value == null) {
                    PatchValue.Present(null)
                } else {
                    val parsed = parseUuid(raw.value, "avatarId")
                    avatarRepository.findActiveById(parsed)
                        ?: throw DomainRuleException(
                            code = "INVALID_AVATAR",
                            message = "The selected avatar is not available",
                        )
                    PatchValue.Present(parsed)
                }
            }
        }

        val parsedFactionId: UUID? = when (val raw = command.factionId) {
            PatchValue.Absent -> null
            is PatchValue.Present -> raw.value?.let { rawValue ->
                val parsed = parseUuid(rawValue, "factionId")
                factionRepository.findActiveById(parsed)
                    ?: throw DomainRuleException(
                        code = "INVALID_FACTION",
                        message = "The selected faction is not available",
                    )
                parsed
            }
        }

        val timezonePatch: PatchValue<PlayerTimezone> = when (val raw = command.timezone) {
            PatchValue.Absent -> PatchValue.Absent
            is PatchValue.Present -> PatchValue.Present(PlayerTimezone.parse(raw.value, "timezone"))
        }

        playerLockPort.acquirePlayerLock(command.playerId)
        val now = clockPort.now()
        val existing = playerProfileRepository.findByPlayerIdForUpdate(command.playerId)
        val currentVersion = existing?.version ?: 0L
        if (command.expectedVersion != null && command.expectedVersion != currentVersion) {
            throw ProfileVersionConflictException(command.expectedVersion, currentVersion)
        }

        val factionIdPatch: PatchValue<UUID> = when (val raw = command.factionId) {
            PatchValue.Absent -> PatchValue.Absent
            is PatchValue.Present -> {
                if (raw.value == null) {
                    if (existing?.factionId != null) {
                        throw DomainConflictException(
                            code = "FACTION_ALREADY_SELECTED",
                            message = "Player faction has already been chosen and cannot be cleared",
                        )
                    }
                    throw DomainValidationException("Faction cannot be null", "factionId")
                }
                PatchValue.Present(requireNotNull(parsedFactionId))
            }
        }

        val base = existing ?: PlayerProfile.createNew(command.playerId, now)
        val updated = base.update(
            displayNamePatch = displayNamePatch,
            avatarIdPatch = avatarIdPatch,
            factionIdPatch = factionIdPatch,
            timezonePatch = timezonePatch,
            now = now,
        )
        val saved = playerProfileRepository.save(updated)
        val latestInit = gameInitializationRepository.findLatestByPlayerId(command.playerId)
        return assembler.toProfileResult(command.playerId, saved, latestInit)
    }

    private fun parseUuid(raw: String, field: String): UUID {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            throw DomainValidationException("$field must be a valid UUID", field)
        }
        return try {
            UUID.fromString(trimmed)
        } catch (exception: IllegalArgumentException) {
            throw DomainValidationException("$field must be a valid UUID", field, exception)
        }
    }
}
