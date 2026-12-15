package it.uni.monstertamer.economy.adapter.outbound.client

import io.quarkus.oidc.client.filter.OidcClientFilter
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@RegisterRestClient(configKey = "collection-team")
@OidcClientFilter
@Path("/internal/v1/collection/encounters")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
interface CollectionSettlementClient {
    @POST
    @Path("/consequences")
    fun applyConsequences(
        @HeaderParam("Idempotency-Key") idempotencyKey: String,
        @HeaderParam("X-Correlation-ID") correlationId: String,
        request: ApplyEncounterConsequencesRequest,
    ): Response
}

data class ApplyEncounterConsequencesRequest(
    val playerId: String,
    val encounterId: String,
    val outcome: String,
    val teamMonsters: List<BattleMonsterOutcomeRequest>,
    val knockedOutOrder: List<String> = emptyList(),
    val flightPenaltyMonsterId: String?,
    val defeatedOpponent: DefeatedOpponentRequest?,
)

data class BattleMonsterOutcomeRequest(
    val ownedMonsterId: String,
    val remainingHp: Int,
)

data class DefeatedOpponentRequest(
    val speciesId: String,
    val level: Int,
)
