package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException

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
        fun parse(raw: String, field: String = "type"): ElementType {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException(
                    "Unsupported element type; expected one of ${entries.joinToString { it.name }}",
                    field,
                )
        }
    }
}

enum class EncounterStatus {
    ACTIVE,
    VICTORY,
    DEFEAT,
    FLIGHT,
    ;

    val terminal: Boolean
        get() = this != ACTIVE
}

enum class EncounterPhase {
    AWAITING_ACTION,
    AWAITING_FORCED_SWITCH,
    COMPLETED,
}

enum class ActionType {
    ATTACK,
    SWITCH,
    FLIGHT,
    ;

    companion object {
        fun parse(raw: String, field: String = "type"): ActionType {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException(
                    "Unsupported encounter action type; expected one of ${entries.joinToString { it.name }}",
                    field,
                )
        }
    }
}

enum class OptionSetStatus {
    PENDING,
    CONSUMED,
}

enum class CombatSide {
    PLAYER,
    OPPONENT,
}

enum class OutboxStatus {
    PENDING,
    PUBLISHED,
    FAILED,
}
