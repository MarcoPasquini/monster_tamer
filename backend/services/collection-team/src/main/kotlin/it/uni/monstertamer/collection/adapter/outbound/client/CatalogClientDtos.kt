package it.uni.monstertamer.collection.adapter.outbound.client

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogSpeciesStatsDto(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogSpeciesDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val description: String,
    val imageUrl: String,
    val baseStats: CatalogSpeciesStatsDto,
    val abilities: List<CatalogAbilityDto>,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CatalogSpeciesListDto(
    val species: List<CatalogSpeciesDto>,
)
