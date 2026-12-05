package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainValidationException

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
                ?: throw DomainValidationException("Unknown elemental type '$raw'", field)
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
