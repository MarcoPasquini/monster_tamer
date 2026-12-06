package it.uni.monstertamer.encounter.adapter.outbound.client

import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/teams")
@RegisterRestClient(configKey = "collection-team")
@Produces(MediaType.APPLICATION_JSON)
interface TeamRestClient {
    @GET
    @Path("/current")
    fun getCurrentTeam(
        @HeaderParam("Authorization") authorization: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): CurrentTeamClientDto
}
