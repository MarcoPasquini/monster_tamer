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

@Path("/api/v1")
@RegisterRestClient(configKey = "collection-team")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface CollectionTeamRestClient {
    @GET
    @Path("/roster/monsters")
    fun listRoster(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/teams/current")
    fun getCurrentTeam(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>
}
