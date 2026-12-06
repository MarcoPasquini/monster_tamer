package it.uni.monstertamer.encounter.adapter.outbound.client

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogStatsDto(
    val hp: Int = 0,
    val attack: Int = 0,
    val speed: Int = 0,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogAbilityDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val type: String = "",
    val power: Int = 0,
    val accuracy: Int = 0,
    val description: String = "",
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogSpeciesDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val type: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val baseStats: CatalogStatsDto = CatalogStatsDto(),
    val abilities: List<CatalogAbilityDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogSpeciesListDto(
    val species: List<CatalogSpeciesDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogTypeEffectivenessEntryDto(
    val attackingType: String = "",
    val defendingType: String = "",
    val multiplier: Double = 1.0,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogTypeEffectivenessDto(
    val types: List<String> = emptyList(),
    val entries: List<CatalogTypeEffectivenessEntryDto> = emptyList(),
)
