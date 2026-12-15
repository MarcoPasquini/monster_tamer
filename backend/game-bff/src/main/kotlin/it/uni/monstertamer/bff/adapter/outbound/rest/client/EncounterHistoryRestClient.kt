package it.uni.monstertamer.bff.adapter.outbound.rest.client

import io.quarkus.oidc.token.propagation.common.AccessToken
import io.smallrye.mutiny.Uni
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/history/encounters")
@RegisterRestClient(configKey = "encounter-history")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface EncounterHistoryRestClient {
    @GET
    fun listEncounters(
        @QueryParam("limit") limit: Int,
        @QueryParam("offset") offset: Int,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/{encounterId}")
    fun getEncounterById(
        @PathParam("encounterId") encounterId: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>
}
