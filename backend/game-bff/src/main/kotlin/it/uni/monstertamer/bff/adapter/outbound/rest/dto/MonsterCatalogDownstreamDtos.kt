package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamCatalogAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSpeciesStatsDto(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSpeciesDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val description: String,
    val imageUrl: String,
    val asciiArtUrl: String,
    val baseStats: DownstreamSpeciesStatsDto,
    val abilities: List<DownstreamCatalogAbilityDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSpeciesCatalogDto(
    val species: List<DownstreamSpeciesDto> = emptyList(),
)
