package it.uni.monstertamer.history.domain.model

import it.uni.monstertamer.history.domain.exception.DomainValidationException

enum class EncounterOutcome {
    VICTORY,
    DEFEAT,
    FLIGHT,
    ;

    companion object {
        fun parse(raw: String, field: String = "outcome"): EncounterOutcome {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unknown encounter outcome '$raw'", field)
        }
    }
}

enum class ElementType {
    FIRE,
    WATER,
    GRASS,
    ELECTRIC,
    EARTH,
    ICE,
    NORMAL,
    ;

    companion object {
        fun parse(raw: String, field: String = "elementType"): ElementType {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unknown element type '$raw'", field)
        }
    }
}

enum class AcquisitionOutcome {
    NONE,
    ACQUIRED,
    UPGRADED,
    DUPLICATE_BONUS_ELIGIBLE,
    ;

    companion object {
        fun parse(raw: String, field: String = "acquisitionOutcome"): AcquisitionOutcome {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unknown acquisition outcome '$raw'", field)
        }
    }
}

enum class MonsterStatus {
    AVAILABLE,
    KNOCKED_DOWN,
    ;

    companion object {
        fun parse(raw: String, field: String = "status"): MonsterStatus {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unknown monster status '$raw'", field)
        }
    }
}
