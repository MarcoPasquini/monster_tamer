package it.uni.monstertamer.catalog.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.TypeEffectivenessResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.catalog.adapter.inbound.rest.mapper.CatalogRestMapper
import it.uni.monstertamer.catalog.application.query.GetAbilityByIdQuery
import it.uni.monstertamer.catalog.application.query.GetSpeciesByIdQuery
import it.uni.monstertamer.catalog.application.query.GetTypeEffectivenessQuery
import it.uni.monstertamer.catalog.application.query.ListAbilitiesQuery
import it.uni.monstertamer.catalog.application.query.ListSpeciesQuery
import it.uni.monstertamer.catalog.application.usecase.GetAbilityByIdUseCase
import it.uni.monstertamer.catalog.application.usecase.GetSpeciesByIdUseCase
import it.uni.monstertamer.catalog.application.usecase.GetTypeEffectivenessUseCase
import it.uni.monstertamer.catalog.application.usecase.ListAbilitiesUseCase
import it.uni.monstertamer.catalog.application.usecase.ListSpeciesUseCase
import it.uni.monstertamer.catalog.config.CatalogAssetsConfiguration
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import java.util.UUID

@Path("/api/v1/catalog")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Monster Catalog", description = "Authenticated public catalog queries for species, abilities, and elemental type effectiveness")
@SecurityRequirement(name = "bearerAuth")
class CatalogResource(
    private val listSpecies: ListSpeciesUseCase,
    private val getSpeciesById: GetSpeciesByIdUseCase,
    private val listAbilities: ListAbilitiesUseCase,
    private val getAbilityById: GetAbilityByIdUseCase,
    private val getTypeEffectiveness: GetTypeEffectivenessUseCase,
    private val assetsConfig: CatalogAssetsConfiguration,
) {
    @GET
    @Path("/species")
    @Operation(
        summary = "List monster species",
        description = "Returns monster species ordered deterministically, optionally filtered by elemental type or name/code substring.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Filtered list of monster species",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = SpeciesCatalogResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid elemental type filter (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun listSpecies(
        @Parameter(
            description = "Optional elemental type filter",
            required = false,
            schema = Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"]),
        )
        @QueryParam("type") type: String? = null,
        @Parameter(description = "Optional case-insensitive name or code filter", required = false)
        @QueryParam("name") name: String? = null,
    ): SpeciesCatalogResponse = CatalogRestMapper.toResponse(
        listSpecies.execute(ListSpeciesQuery(type = type, name = name)),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/species/{speciesId}")
    @Operation(
        summary = "Get monster species by ID",
        description = "Returns full reference details, base stats, abilities, and asset URLs for one monster species.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Monster species details",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = SpeciesResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed speciesId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Species not found (SPECIES_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getSpecies(
        @Parameter(description = "Monster species UUID", required = true, schema = Schema(format = "uuid"))
        @PathParam("speciesId") speciesId: String,
    ): SpeciesResponse = CatalogRestMapper.toResponse(
        getSpeciesById.execute(GetSpeciesByIdQuery(parseUuid(speciesId, "speciesId"))),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/abilities")
    @Operation(
        summary = "List monster abilities",
        description = "Returns monster abilities ordered deterministically, optionally filtered by elemental type.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Filtered list of abilities",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = AbilityCatalogResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid elemental type filter (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun listAbilities(
        @Parameter(
            description = "Optional elemental type filter",
            required = false,
            schema = Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"]),
        )
        @QueryParam("type") type: String? = null,
    ): AbilityCatalogResponse =
        CatalogRestMapper.toResponse(listAbilities.execute(ListAbilitiesQuery(type = type)))

    @GET
    @Path("/abilities/{abilityId}")
    @Operation(
        summary = "Get ability by ID",
        description = "Returns detailed reference data for one monster ability.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Ability details",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = AbilityResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed abilityId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Ability not found (ABILITY_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getAbility(
        @Parameter(description = "Ability UUID", required = true, schema = Schema(format = "uuid"))
        @PathParam("abilityId") abilityId: String,
    ): AbilityResponse =
        CatalogRestMapper.toResponse(getAbilityById.execute(GetAbilityByIdQuery(parseUuid(abilityId, "abilityId"))))

    @GET
    @Path("/type-effectiveness")
    @Operation(
        summary = "Get elemental type effectiveness matrix",
        description = "Returns elemental effectiveness multipliers, optionally filtered by attackingType and/or defendingType.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Elemental type effectiveness multipliers",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = TypeEffectivenessResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid attackingType or defendingType filter (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getTypeEffectiveness(
        @Parameter(
            description = "Optional attacking elemental type filter",
            required = false,
            schema = Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"]),
        )
        @QueryParam("attackingType") attackingType: String? = null,
        @Parameter(
            description = "Optional defending elemental type filter",
            required = false,
            schema = Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"]),
        )
        @QueryParam("defendingType") defendingType: String? = null,
    ): TypeEffectivenessResponse = CatalogRestMapper.toResponse(
        getTypeEffectiveness.execute(
            GetTypeEffectivenessQuery(
                attackingType = attackingType,
                defendingType = defendingType,
            ),
        ),
    )

    private fun parseUuid(raw: String, field: String): UUID = try {
        UUID.fromString(raw.trim())
    } catch (exception: IllegalArgumentException) {
        throw DomainValidationException("'$raw' is not a valid UUID", field, exception)
    }
}
