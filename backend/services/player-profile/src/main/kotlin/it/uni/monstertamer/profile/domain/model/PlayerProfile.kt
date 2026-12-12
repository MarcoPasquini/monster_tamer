package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

data class PlayerProfile(
    val playerId: UUID,
    val displayName: DisplayName?,
    val avatarId: UUID?,
    val factionId: UUID?,
    val timezone: PlayerTimezone,
    val initialized: Boolean,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    init {
        if (version < 0L) {
            throw DomainValidationException("Profile version must be non-negative", "version")
        }
        if (initialized && initializedAt == null) {
            throw DomainValidationException("Initialized profile must record initializedAt", "initializedAt")
        }
        if (!initialized && initializedAt != null) {
            throw DomainValidationException("Uninitialized profile must not record initializedAt", "initializedAt")
        }
    }

    fun update(
        displayNamePatch: PatchValue<DisplayName> = PatchValue.Absent,
        avatarIdPatch: PatchValue<UUID?> = PatchValue.Absent,
        factionIdPatch: PatchValue<UUID> = PatchValue.Absent,
        timezonePatch: PatchValue<PlayerTimezone> = PatchValue.Absent,
        now: Instant,
    ): PlayerProfile {
        val nextDisplayName = when (displayNamePatch) {
            PatchValue.Absent -> displayName
            is PatchValue.Present -> displayNamePatch.value
        }
        val nextAvatarId = when (avatarIdPatch) {
            PatchValue.Absent -> avatarId
            is PatchValue.Present -> avatarIdPatch.value
        }
        val nextFactionId = when (factionIdPatch) {
            PatchValue.Absent -> factionId
            is PatchValue.Present -> {
                if (factionId != null && factionId != factionIdPatch.value) {
                    throw DomainConflictException(
                        code = "FACTION_ALREADY_SELECTED",
                        message = "Player faction has already been chosen and cannot be changed",
                    )
                }
                factionIdPatch.value
            }
        }
        val nextTimezone = when (timezonePatch) {
            PatchValue.Absent -> timezone
            is PatchValue.Present -> timezonePatch.value
        }
        return copy(
            displayName = nextDisplayName,
            avatarId = nextAvatarId,
            factionId = nextFactionId,
            timezone = nextTimezone,
            version = version + 1L,
            updatedAt = now,
        )
    }

    fun markInitialized(now: Instant): PlayerProfile {
        if (initialized) {
            throw DomainConflictException(
                code = "GAME_ALREADY_INITIALIZED",
                message = "Game initialization has already been completed for this player",
            )
        }
        return copy(
            initialized = true,
            initializedAt = now,
            version = version + 1L,
            updatedAt = now,
        )
    }

    companion object {
        fun createNew(playerId: UUID, now: Instant): PlayerProfile = PlayerProfile(
            playerId = playerId,
            displayName = null,
            avatarId = null,
            factionId = null,
            timezone = PlayerTimezone.UTC,
            initialized = false,
            initializedAt = null,
            version = 0L,
            createdAt = now,
            updatedAt = now,
        )
    }
}
