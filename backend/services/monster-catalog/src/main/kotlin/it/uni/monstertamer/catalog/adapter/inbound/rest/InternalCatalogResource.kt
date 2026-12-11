package it.uni.monstertamer.catalog.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesResponse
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
import java.util.UUID

@Path("/internal/v1/catalog")
@Authenticated
@RequireServiceClient(
    audience = "monster-catalog-internal",
    scope = "catalog:read",
    clients = ["collection-team"],
)
@Produces(MediaType.APPLICATION_JSON)
class InternalCatalogResource(
    private val listSpecies: ListSpeciesUseCase,
    private val getSpeciesById: GetSpeciesByIdUseCase,
    private val assetsConfig: CatalogAssetsConfiguration,
) {
    @GET
    @Path("/species")
    fun listSpecies(): SpeciesCatalogResponse = CatalogRestMapper.toResponse(
        listSpecies.execute(ListSpeciesQuery()),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/species/{speciesId}")
    fun getSpecies(@PathParam("speciesId") speciesId: String): SpeciesResponse = CatalogRestMapper.toResponse(
        getSpeciesById.execute(GetSpeciesByIdQuery(parseUuid(speciesId, "speciesId"))),
        assetsConfig.baseUrl(),
    )

    private fun parseUuid(raw: String, field: String): UUID = try {
        UUID.fromString(raw.trim())
    } catch (exception: IllegalArgumentException) {
        throw DomainValidationException("'$raw' is not a valid UUID", field, exception)
    }
}
