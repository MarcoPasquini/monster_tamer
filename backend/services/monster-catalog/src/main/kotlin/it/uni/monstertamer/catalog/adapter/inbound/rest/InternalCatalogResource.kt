package it.uni.monstertamer.catalog.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.catalog.adapter.inbound.rest.mapper.CatalogRestMapper
import it.uni.monstertamer.catalog.application.query.GetSpeciesByIdQuery
import it.uni.monstertamer.catalog.application.query.ListSpeciesQuery
import it.uni.monstertamer.catalog.application.usecase.GetSpeciesByIdUseCase
import it.uni.monstertamer.catalog.application.usecase.ListSpeciesUseCase
import it.uni.monstertamer.catalog.config.CatalogAssetsConfiguration
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.RequireServiceClient
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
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

@Path("/internal/v1/catalog")
@Authenticated
@RequireServiceClient(
    audience = "monster-catalog-internal",
    scope = "catalog:read",
    clients = ["collection-team"],
)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Internal Catalog", description = "Service-to-service catalog endpoints (never routed publicly via Traefik)")
@SecurityRequirement(name = "bearerAuth")
class InternalCatalogResource(
    private val listSpecies: ListSpeciesUseCase,
    private val getSpeciesById: GetSpeciesByIdUseCase,
    private val assetsConfig: CatalogAssetsConfiguration,
) {
    @GET
    @Path("/species")
    @Operation(
        summary = "List monster species (internal)",
        description = "Internal service-to-service endpoint returning all monster species for authorized backend callers.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "All monster species",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = SpeciesCatalogResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Unauthorized service client, audience, or scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun listSpecies(): SpeciesCatalogResponse = CatalogRestMapper.toResponse(
        listSpecies.execute(ListSpeciesQuery()),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/species/{speciesId}")
    @Operation(
        summary = "Get monster species by ID (internal)",
        description = "Internal service-to-service endpoint returning one monster species for authorized backend callers.",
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
                description = "Unauthorized service client, audience, or scope",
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

    private fun parseUuid(raw: String, field: String): UUID = try {
        UUID.fromString(raw.trim())
    } catch (exception: IllegalArgumentException) {
        throw DomainValidationException("'$raw' is not a valid UUID", field, exception)
    }
}
