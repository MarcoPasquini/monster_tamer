package it.uni.monstertamer.catalog.adapter.inbound.rest.mapper

import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesStatsResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.TypeEffectivenessEntryResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.TypeEffectivenessResponse
import it.uni.monstertamer.catalog.application.result.AbilityCatalogResult
import it.uni.monstertamer.catalog.application.result.AbilityResult
import it.uni.monstertamer.catalog.application.result.SpeciesCatalogResult
import it.uni.monstertamer.catalog.application.result.SpeciesResult
import it.uni.monstertamer.catalog.application.result.TypeEffectivenessResult

object CatalogRestMapper {
    fun toResponse(result: SpeciesCatalogResult, assetsBaseUrl: String): SpeciesCatalogResponse =
        SpeciesCatalogResponse(species = result.species.map { toResponse(it, assetsBaseUrl) })

    fun toResponse(result: SpeciesResult, assetsBaseUrl: String): SpeciesResponse = SpeciesResponse(
        id = result.id.toString(),
        code = result.code,
        name = result.name,
        type = result.type.name,
        description = result.description,
        imageUrl = resolveAssetUrl(assetsBaseUrl, result.imageKey),
        asciiArtUrl = resolveAssetUrl(assetsBaseUrl, result.asciiArtKey),
        baseStats = SpeciesStatsResponse(
            hp = result.baseStats.hp,
            attack = result.baseStats.attack,
            speed = result.baseStats.speed,
        ),
        abilities = result.abilities.map(::toResponse),
    )

    fun resolveAssetUrl(assetsBaseUrl: String, assetKey: String): String {
        val normalizedBase = assetsBaseUrl.trim().trimEnd('/')
        val normalizedKey = assetKey.trim().trimStart('/')
        return "$normalizedBase/$normalizedKey"
    }

    fun toResponse(result: AbilityCatalogResult): AbilityCatalogResponse =
        AbilityCatalogResponse(abilities = result.abilities.map(::toResponse))

    fun toResponse(result: AbilityResult): AbilityResponse = AbilityResponse(
        id = result.id.toString(),
        code = result.code,
        name = result.name,
        type = result.type.name,
        power = result.power,
        accuracy = result.accuracy,
        description = result.description,
    )

    fun toResponse(result: TypeEffectivenessResult): TypeEffectivenessResponse = TypeEffectivenessResponse(
        types = result.types.map { it.name },
        entries = result.entries.map {
            TypeEffectivenessEntryResponse(
                attackingType = it.attackingType.name,
                defendingType = it.defendingType.name,
                multiplier = it.multiplier,
            )
        },
    )
}
