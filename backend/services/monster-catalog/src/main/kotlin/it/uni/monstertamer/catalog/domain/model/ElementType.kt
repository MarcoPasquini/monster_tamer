package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException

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
                    "Unknown element type '$raw'. Expected one of: ${entries.joinToString(", ") { it.name }}",
                    field,
                )
        }
    }
}
