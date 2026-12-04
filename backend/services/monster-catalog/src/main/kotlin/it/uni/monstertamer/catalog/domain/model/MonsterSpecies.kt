package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import java.util.UUID

data class MonsterSpecies(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val description: String,
    val imagePath: String,
    val baseStats: SpeciesStats,
    val abilities: List<Ability>,
) {
    init {
        if (!CODE_PATTERN.matches(code)) {
            throw DomainValidationException("Species code must match ^[a-z0-9-]{2,64}$", "code")
        }
        if (name.isBlank() || name.length > MAX_NAME_LENGTH) {
            throw DomainValidationException("Species name must be between 1 and $MAX_NAME_LENGTH characters", "name")
        }
        if (description.isBlank() || description.length > MAX_DESCRIPTION_LENGTH) {
            throw DomainValidationException(
                "Species description must be between 1 and $MAX_DESCRIPTION_LENGTH characters",
                "description",
            )
        }
        if (!IMAGE_PATH_PATTERN.matches(imagePath)) {
            throw DomainValidationException(
                "Species imagePath must be a static asset path under /species/<slug>.(svg|png|webp)",
                "imagePath",
            )
        }
        if (abilities.isEmpty()) {
            throw DomainValidationException("Species must define at least one ability", "abilities")
        }
        if (abilities.distinctBy { it.id }.size != abilities.size) {
            throw DomainValidationException("Species abilities must be distinct", "abilities")
        }
    }

    companion object {
        private val CODE_PATTERN = Regex("^[a-z0-9-]{2,64}$")
        private val IMAGE_PATH_PATTERN = Regex("^/species/[a-z0-9-]+\\.(svg|png|webp)$")
        private const val MAX_NAME_LENGTH = 100
        private const val MAX_DESCRIPTION_LENGTH = 500
    }
}
