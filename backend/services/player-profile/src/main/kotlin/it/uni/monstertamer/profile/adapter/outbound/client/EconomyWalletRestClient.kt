package it.uni.monstertamer.profile.adapter.outbound.client

import io.quarkus.oidc.token.propagation.common.AccessToken
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/api/v1/economy")
@RegisterRestClient(configKey = "economy-progression")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface EconomyWalletRestClient {
    @GET
    @Path("/wallet")
    fun getWallet(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Response
}
