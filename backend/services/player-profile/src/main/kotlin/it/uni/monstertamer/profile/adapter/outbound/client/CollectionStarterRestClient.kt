package it.uni.monstertamer.profile.adapter.outbound.client

import io.quarkus.oidc.client.filter.OidcClientFilter
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/internal/v1/collection")
@RegisterRestClient(configKey = "collection-team")
@OidcClientFilter
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
interface CollectionStarterRestClient {
    @POST
    @Path("/starters")
    fun grantStarters(
        @HeaderParam("Idempotency-Key") idempotencyKey: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
        request: GrantStartersClientRequest,
    ): Response
}

data class GrantStartersClientRequest(
    val playerId: String,
    val speciesIds: List<String>,
)
