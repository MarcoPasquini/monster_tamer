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

@Path("/api/v1/economy")
@RegisterRestClient(configKey = "economy-progression")
@AccessToken
@Produces(MediaType.APPLICATION_JSON)
interface EconomyProgressionRestClient {
    @GET
    @Path("/wallet")
    fun getWallet(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/daily-bonus")
    fun getDailyBonusStatus(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/potions")
    fun getPotionOptions(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/upgrades/quote")
    fun getLevelUpgradeQuote(
        @QueryParam("ownedMonsterId") ownedMonsterId: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>

    @GET
    @Path("/settlements/{encounterId}")
    fun getEncounterSettlementStatus(
        @PathParam("encounterId") encounterId: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Uni<Response>
}
