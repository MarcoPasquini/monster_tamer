package it.uni.monstertamer.bff.adapter.outbound.rest.client

import io.quarkus.oidc.token.propagation.common.AccessToken
import io.smallrye.mutiny.Uni
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/encounters")
@RegisterRestClient(configKey = "encounter")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface EncounterRestClient {
    @GET
    @Path("/active")
    fun getActiveEncounter(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @POST
    @Path("/options")
    fun getEncounterOptions(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>
}
