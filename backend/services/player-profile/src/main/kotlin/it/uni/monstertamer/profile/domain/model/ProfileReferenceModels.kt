package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import java.time.DateTimeException
import java.time.ZoneId
import java.time.zone.ZoneRulesException
import java.util.Locale
import java.util.UUID

enum class ElementAffinity {
    FIRE,
    WATER,
    GRASS,
    ELECTRIC,
    EARTH,
    ICE,
    NORMAL,
    ;

    companion object {
        fun parse(raw: String, field: String): ElementAffinity {
            val normalized = raw.trim().uppercase(Locale.ROOT)
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unsupported element affinity '$raw'", field)
        }
    }
}

data class AvatarOption(
    val id: UUID,
    val code: String,
    val name: String,
    val imageKey: String,
    val active: Boolean,
    val sortOrder: Int,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Avatar code must not be blank", "code")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Avatar name must not be blank", "name")
        }
        if (imageKey.isBlank()) {
            throw DomainValidationException("Avatar imageKey must not be blank", "imageKey")
        }
        if (sortOrder < 0) {
            throw DomainValidationException("Avatar sortOrder must be non-negative", "sortOrder")
        }
    }
}

data class FactionOption(
    val id: UUID,
    val code: String,
    val name: String,
    val description: String,
    val affinityElement: ElementAffinity,
    val active: Boolean,
    val sortOrder: Int,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Faction code must not be blank", "code")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Faction name must not be blank", "name")
        }
        if (description.isBlank()) {
            throw DomainValidationException("Faction description must not be blank", "description")
        }
        if (sortOrder < 0) {
            throw DomainValidationException("Faction sortOrder must be non-negative", "sortOrder")
        }
    }
}

@ConsistentCopyVisibility
data class DisplayName private constructor(
    val value: String,
) {
    val normalized: String = value.lowercase(Locale.ROOT)

    companion object {
        const val MIN_LENGTH = 3
        const val MAX_LENGTH = 32
        private val ALLOWED_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9 ._'-]{1,30}[A-Za-z0-9]$")

        fun parse(raw: String?, field: String = "displayName"): DisplayName {
            if (raw == null) {
                throw DomainValidationException("Display name must not be null", field)
            }
            val trimmed = raw.trim()
            if (trimmed.length !in MIN_LENGTH..MAX_LENGTH) {
                throw DomainValidationException(
                    "Display name must be between $MIN_LENGTH and $MAX_LENGTH characters",
                    field,
                )
            }
            if (trimmed.contains("  ")) {
                throw DomainValidationException("Display name must not contain consecutive spaces", field)
            }
            if (!ALLOWED_PATTERN.matches(trimmed)) {
                throw DomainValidationException(
                    "Display name must start and end with a letter or digit and contain only letters, digits, spaces, '.', '_', '-', or '''",
                    field,
                )
            }
            return DisplayName(trimmed)
        }

        fun reconstitute(value: String): DisplayName = parse(value)
    }
}

@ConsistentCopyVisibility
data class PlayerTimezone private constructor(
    val zoneId: String,
) {
    fun toZoneId(): ZoneId = ZoneId.of(zoneId)

    companion object {
        const val MAX_LENGTH = 64
        val UTC = PlayerTimezone("UTC")

        fun parse(raw: String?, field: String = "timezone"): PlayerTimezone {
            if (raw == null) {
                throw DomainValidationException("Timezone must not be null", field)
            }
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) {
                throw DomainValidationException("Timezone must be a valid IANA zone identifier", field)
            }
            val validated = try {
                ZoneId.of(trimmed)
            } catch (exception: ZoneRulesException) {
                throw DomainValidationException("Unknown IANA timezone '$trimmed'", field, exception)
            } catch (exception: DateTimeException) {
                throw DomainValidationException("Invalid timezone format '$trimmed'", field, exception)
            }
            return PlayerTimezone(validated.id)
        }
    }
}
