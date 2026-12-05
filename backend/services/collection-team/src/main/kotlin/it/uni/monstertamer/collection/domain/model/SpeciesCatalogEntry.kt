package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.stats.BaseStats
import java.util.UUID

data class SpeciesAbility(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Ability code cannot be blank", "abilities")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Ability name cannot be blank", "abilities")
        }
        if (power <= 0) {
            throw DomainValidationException("Ability power must be positive", "abilities")
        }
        if (accuracy !in 1..100) {
            throw DomainValidationException("Ability accuracy must be between 1 and 100", "abilities")
        }
    }
}

data class SpeciesCatalogEntry(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val description: String,
    val imagePath: String,
    val baseStats: BaseStats,
    val abilities: List<SpeciesAbility>,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Species code cannot be blank", "speciesId")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Species name cannot be blank", "speciesId")
        }
        if (imagePath.isBlank()) {
            throw DomainValidationException("Species imagePath cannot be blank", "speciesId")
        }
    }
}
