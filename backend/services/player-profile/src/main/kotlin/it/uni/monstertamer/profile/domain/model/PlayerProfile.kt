package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class PlayerProfile(
    val playerId: UUID,
    val username: String? = null,
    val displayName: DisplayName?,
    val avatarId: UUID?,
    val timezone: PlayerTimezone,
    val initialized: Boolean,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val normalizedUsername: String?
        get() = username?.lowercase(Locale.ROOT)

    init {
        if (username != null && (username.isBlank() || username.length > MAX_USERNAME_LENGTH)) {
            throw DomainValidationException(
                "Projected username must be non-blank and at most $MAX_USERNAME_LENGTH characters",
                "username",
            )
        }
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

    fun projectUsername(rawUsername: String?, now: Instant): PlayerProfile {
        val projected = normalizeProjectedUsername(rawUsername) ?: return this
        if (projected == username) {
            return this
        }
        return copy(
            username = projected,
            updatedAt = now,
        )
    }

    fun update(
        displayNamePatch: PatchValue<DisplayName> = PatchValue.Absent,
        avatarIdPatch: PatchValue<UUID?> = PatchValue.Absent,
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
        val nextTimezone = when (timezonePatch) {
            PatchValue.Absent -> timezone
            is PatchValue.Present -> timezonePatch.value
        }
        return copy(
            displayName = nextDisplayName,
            avatarId = nextAvatarId,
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
        const val MAX_USERNAME_LENGTH = 128

        fun normalizeProjectedUsername(rawUsername: String?): String? = rawUsername
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.take(MAX_USERNAME_LENGTH)

        fun createNew(
            playerId: UUID,
            now: Instant,
            username: String? = null,
        ): PlayerProfile = PlayerProfile(
            playerId = playerId,
            username = normalizeProjectedUsername(username),
            displayName = null,
            avatarId = null,
            timezone = PlayerTimezone.UTC,
            initialized = false,
            initializedAt = null,
            version = 0L,
            createdAt = now,
            updatedAt = now,
        )
    }
}
