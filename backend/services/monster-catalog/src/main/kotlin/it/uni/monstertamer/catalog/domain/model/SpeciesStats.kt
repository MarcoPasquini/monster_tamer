package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException

data class SpeciesStats(
    val hp: Int,
    val attack: Int,
    val speed: Int,
) {
    init {
        if (hp <= 0) {
            throw DomainValidationException("Base HP must be positive", "baseStats.hp")
        }
        if (attack <= 0) {
            throw DomainValidationException("Base attack must be positive", "baseStats.attack")
        }
        if (speed <= 0) {
            throw DomainValidationException("Base speed must be positive", "baseStats.speed")
        }
    }
}
