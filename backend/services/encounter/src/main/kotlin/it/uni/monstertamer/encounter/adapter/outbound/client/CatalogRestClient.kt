package it.uni.monstertamer.encounter.adapter.outbound.client

import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/catalog")
@RegisterRestClient(configKey = "monster-catalog")
@Produces(MediaType.APPLICATION_JSON)
interface CatalogRestClient {
    @GET
    @Path("/species")
    fun listSpecies(
        @HeaderParam("Authorization") authorization: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CatalogSpeciesListDto

    @GET
    @Path("/species/{speciesId}")
    fun getSpeciesById(
        @PathParam("speciesId") speciesId: String,
        @HeaderParam("Authorization") authorization: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CatalogSpeciesDto

    @GET
    @Path("/type-effectiveness")
    fun getTypeEffectiveness(
        @HeaderParam("Authorization") authorization: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CatalogTypeEffectivenessDto
}
