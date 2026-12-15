package it.uni.monstertamer.economy.adapter.outbound.client

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import io.quarkus.oidc.client.filter.OidcClientFilter
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@RegisterRestClient(configKey = "collection-team")
@OidcClientFilter
@Path("/internal/v1/collection/purchases")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
interface CollectionTeamClient {
    @POST
    @Path("/prevalidate")
    fun prevalidate(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
        request: PrevalidatePurchaseRequest,
    ): Response

    @POST
    @Path("/heal")
    fun applyHeal(
        @HeaderParam("Idempotency-Key") idempotencyKey: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
        request: ApplyHealRequest,
    ): Response

    @POST
    @Path("/upgrade")
    fun applyUpgrade(
        @HeaderParam("Idempotency-Key") idempotencyKey: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
        request: ApplyUpgradeRequest,
    ): Response
}

data class PrevalidatePurchaseRequest(
    val playerId: String,
    val ownedMonsterId: String,
    val operationType: String,
    val healAmount: Int?,
)

data class ApplyHealRequest(
    val playerId: String,
    val ownedMonsterId: String,
    val healAmount: Int,
)

data class ApplyUpgradeRequest(
    val playerId: String,
    val ownedMonsterId: String,
    val expectedCurrentLevel: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionPrevalidationResponse(
    val eligible: Boolean,
    val ownedMonsterId: String,
    val currentLevel: Int,
    val currentHp: Int,
    val maxHp: Int,
    val code: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionUpgradePrevalidationResponse(
    val eligible: Boolean,
    val ownedMonsterId: String,
    val currentLevel: Int,
    val code: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionHealResponse(
    val operationId: String,
    val playerId: String,
    val healedAmount: Int,
    val monster: CollectionHealMonsterResponse,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionHealMonsterResponse(
    val id: String,
    val currentHp: Int,
    val maxHp: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionUpgradeResponse(
    val operationId: String,
    val playerId: String,
    val monster: CollectionUpgradeMonsterResponse,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionUpgradeMonsterResponse(
    val id: String,
    val level: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CollectionProblemResponse(
    val code: String? = null,
)
