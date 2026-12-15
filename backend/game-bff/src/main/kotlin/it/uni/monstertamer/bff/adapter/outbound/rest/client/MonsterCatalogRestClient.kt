package it.uni.monstertamer.bff.adapter.outbound.rest.client

import io.quarkus.oidc.token.propagation.common.AccessToken
import io.smallrye.mutiny.Uni
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/catalog")
@RegisterRestClient(configKey = "monster-catalog")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface MonsterCatalogRestClient {
    @GET
    @Path("/species")
    fun listSpecies(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>
}
