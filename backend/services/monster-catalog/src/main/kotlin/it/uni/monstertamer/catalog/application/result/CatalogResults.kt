package it.uni.monstertamer.catalog.application.result

import it.uni.monstertamer.catalog.domain.model.Ability
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.MonsterSpecies
import it.uni.monstertamer.catalog.domain.model.SpeciesStats
import it.uni.monstertamer.catalog.domain.model.TypeEffectiveness
import java.util.UUID

data class SpeciesStatsResult(
    val hp: Int,
    val attack: Int,
    val speed: Int,
) {
    companion object {
        fun from(stats: SpeciesStats) = SpeciesStatsResult(
            hp = stats.hp,
            attack = stats.attack,
            speed = stats.speed,
        )
    }
}

data class AbilityResult(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    companion object {
        fun from(ability: Ability) = AbilityResult(
            id = ability.id,
            code = ability.code,
            name = ability.name,
            type = ability.type,
            power = ability.power,
            accuracy = ability.accuracy,
            description = ability.description,
        )
    }
}

data class SpeciesResult(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val description: String,
    val imageKey: String,
    val asciiArtKey: String,
    val baseStats: SpeciesStatsResult,
    val abilities: List<AbilityResult>,
) {
    companion object {
        fun from(species: MonsterSpecies) = SpeciesResult(
            id = species.id,
            code = species.code,
            name = species.name,
            type = species.type,
            description = species.description,
            imageKey = species.imageKey,
            asciiArtKey = species.asciiArtKey,
            baseStats = SpeciesStatsResult.from(species.baseStats),
            abilities = species.abilities.map(AbilityResult::from),
        )
    }
}

data class SpeciesCatalogResult(
    val species: List<SpeciesResult>,
)

data class AbilityCatalogResult(
    val abilities: List<AbilityResult>,
)

data class TypeEffectivenessEntryResult(
    val attackingType: ElementType,
    val defendingType: ElementType,
    val multiplier: Double,
) {
    companion object {
        fun from(entry: TypeEffectiveness) = TypeEffectivenessEntryResult(
            attackingType = entry.attackingType,
            defendingType = entry.defendingType,
            multiplier = entry.multiplier,
        )
    }
}

data class TypeEffectivenessResult(
    val types: List<ElementType>,
    val entries: List<TypeEffectivenessEntryResult>,
)
