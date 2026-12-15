package it.uni.monstertamer.economy.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.InitializeWalletRequest
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.InitializeWalletResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.economy.adapter.inbound.rest.mapper.EconomyRestMapper
import it.uni.monstertamer.economy.application.usecase.InitializeWalletUseCase
import it.uni.monstertamer.serviceauth.RequireServiceClient
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import org.jboss.resteasy.reactive.ResponseStatus
import org.jboss.resteasy.reactive.RestResponse

@Path("/internal/v1/economy")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(
    name = "Internal Economy Workflows",
    description = "Service-to-service economy workflow endpoints (never routed publicly via Traefik)",
)
@SecurityRequirement(name = "bearerAuth")
class InternalEconomyResource(
    private val initializeWallet: InitializeWalletUseCase,
) {
    @POST
    @Path("/wallets/initialize")
    @ResponseStatus(201)
    @RequireServiceClient(
        audience = ECONOMY_INTERNAL_AUDIENCE,
        scope = "economy:write",
        clients = ["player-profile"],
    )
    @Operation(
        summary = "Initialize a player's wallet",
        description = "Idempotently persists a player's initial zero-balance wallet row (or preserves an existing wallet) and returns the persisted result. Requires service token for audience economy-progression-internal with economy:write scope from player-profile and an Idempotency-Key header.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "201",
                description = "Wallet initialized (or replayed idempotently)",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON,
                        schema = Schema(implementation = InitializeWalletResponse::class),
                    ),
                ],
            ),
            APIResponse(
                responseCode = "400",
                description = "Missing or invalid Idempotency-Key or playerId",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Unauthorized service client, audience, or scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Idempotency-Key reused for a different playerId",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun initializeWallet(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for wallet initialization",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        request: InitializeWalletRequest?,
    ): RestResponse<InitializeWalletResponse> {
        val result = initializeWallet.execute(request?.playerId, idempotencyKey)
        return RestResponse.status(RestResponse.Status.CREATED, EconomyRestMapper.toResponse(result))
    }

    companion object {
        private const val ECONOMY_INTERNAL_AUDIENCE = "economy-progression-internal"
        private const val PROBLEM_JSON = "application/problem+json"
    }
}
