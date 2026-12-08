package it.uni.monstertamer.collection.adapter.outbound.client

import io.quarkus.oidc.client.filter.OidcClientFilter
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/internal/v1/catalog")
@RegisterRestClient(configKey = "monster-catalog")
@OidcClientFilter
@Produces(MediaType.APPLICATION_JSON)
interface CatalogRestClient {
    @GET
    @Path("/species/{speciesId}")
    fun getSpeciesById(
        @PathParam("speciesId") speciesId: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CatalogSpeciesDto

    @GET
    @Path("/species")
    fun listSpecies(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CatalogSpeciesListDto
}
