package it.uni.monstertamer.collection.adapter.outbound.client

data class CatalogSpeciesStatsDto(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

data class CatalogAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class CatalogSpeciesDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val description: String,
    val imagePath: String,
    val baseStats: CatalogSpeciesStatsDto,
    val abilities: List<CatalogAbilityDto>,
)

data class CatalogSpeciesListDto(
    val species: List<CatalogSpeciesDto>,
)
