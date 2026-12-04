package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import java.util.UUID

data class Ability(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    init {
        if (!CODE_PATTERN.matches(code)) {
            throw DomainValidationException("Ability code must match ^[a-z0-9-]{2,64}$", "code")
        }
        if (name.isBlank() || name.length > MAX_NAME_LENGTH) {
            throw DomainValidationException("Ability name must be between 1 and $MAX_NAME_LENGTH characters", "name")
        }
        if (power <= 0) {
            throw DomainValidationException("Ability power must be positive", "power")
        }
        if (accuracy !in MIN_ACCURACY..MAX_ACCURACY) {
            throw DomainValidationException("Ability accuracy must be between $MIN_ACCURACY and $MAX_ACCURACY", "accuracy")
        }
        if (description.isBlank() || description.length > MAX_DESCRIPTION_LENGTH) {
            throw DomainValidationException(
                "Ability description must be between 1 and $MAX_DESCRIPTION_LENGTH characters",
                "description",
            )
        }
    }

    companion object {
        private val CODE_PATTERN = Regex("^[a-z0-9-]{2,64}$")
        private const val MAX_NAME_LENGTH = 100
        private const val MIN_ACCURACY = 1
        private const val MAX_ACCURACY = 100
        private const val MAX_DESCRIPTION_LENGTH = 500
    }
}
