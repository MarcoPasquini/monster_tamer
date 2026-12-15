package it.uni.monstertamer.catalog.adapter.inbound.rest.dto

import org.eclipse.microprofile.openapi.annotations.media.Schema

data class SpeciesStatsResponse(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

data class AbilityResponse(
    val id: String,
    val code: String,
    val name: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class SpeciesResponse(
    val id: String,
    val code: String,
    val name: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val type: String,
    val description: String,
    val imageUrl: String,
    val asciiArtUrl: String,
    val baseStats: SpeciesStatsResponse,
    val abilities: List<AbilityResponse>,
)

data class SpeciesCatalogResponse(
    val species: List<SpeciesResponse>,
)

data class AbilityCatalogResponse(
    val abilities: List<AbilityResponse>,
)

data class TypeEffectivenessEntryResponse(
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val attackingType: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val defendingType: String,
    val multiplier: Double,
)

data class TypeEffectivenessResponse(
    @field:Schema(description = "All canonical elemental types", minItems = 7, maxItems = 7)
    val types: List<String>,
    val entries: List<TypeEffectivenessEntryResponse>,
)
