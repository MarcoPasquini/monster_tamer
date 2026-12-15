package it.uni.monstertamer.bff.adapter.inbound.rest

import io.quarkus.security.Authenticated
import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.GameBootstrapResponse
import it.uni.monstertamer.bff.adapter.inbound.rest.dto.GamePreparationResponse
import it.uni.monstertamer.bff.adapter.inbound.rest.error.CorrelationIdFilter
import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.bff.adapter.inbound.rest.mapper.GameBffRestMapper
import it.uni.monstertamer.bff.application.query.GetGameBootstrapQuery
import it.uni.monstertamer.bff.application.query.GetGamePreparationQuery
import it.uni.monstertamer.bff.application.usecase.GetGameBootstrapUseCase
import it.uni.monstertamer.bff.application.usecase.GetGamePreparationUseCase
import it.uni.monstertamer.bff.domain.policy.ScreenAggregationPolicy
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.AuthenticatedPlayerResolver
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/game")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Game BFF", description = "Read-only screen aggregation endpoints for game bootstrap and preparation")
@SecurityRequirement(name = "bearerAuth")
class GameResource(
    private val playerResolver: AuthenticatedPlayerResolver,
    private val getGameBootstrap: GetGameBootstrapUseCase,
    private val getGamePreparation: GetGamePreparationUseCase,
) {
    @Context
    lateinit var requestContext: ContainerRequestContext

    @GET
    @Path("/bootstrap")
    @Operation(
        summary = "Get aggregated initial game bootstrap state",
        description = "Read-only parallel aggregation of player profile, friends summary, economy wallet/daily-bonus/potions, collection/team, active encounter, pending settlement status, and recent history (US-03).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Aggregated game bootstrap state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = GameBootstrapResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid pendingEncounterId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or upstream ownership violation",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "405",
                description = "HTTP method not allowed (METHOD_NOT_ALLOWED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "502",
                description = "Required upstream service returned an invalid or failed response (UPSTREAM_BAD_GATEWAY)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Required upstream service is temporarily unavailable (UPSTREAM_UNAVAILABLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "504",
                description = "Required upstream service or screen budget timed out (UPSTREAM_TIMEOUT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getBootstrap(
        @Parameter(
            name = "pendingEncounterId",
            description = "Optional encounter UUID awaiting asynchronous settlement or history projection",
            required = false,
            schema = Schema(format = "uuid"),
        )
        @QueryParam("pendingEncounterId") pendingEncounterId: String? = null,
    ): Uni<GameBootstrapResponse> {
        val playerId = playerResolver.requirePlayerId()
        val parsedPendingId = ScreenAggregationPolicy.parseOptionalUuid(pendingEncounterId, "pendingEncounterId")
        val correlationId = currentCorrelationId()
        return getGameBootstrap.execute(
            GetGameBootstrapQuery(
                playerId = playerId,
                pendingEncounterId = parsedPendingId,
                correlationId = correlationId,
            ),
        ).map(GameBffRestMapper::toResponse)
    }

    @GET
    @Path("/preparation")
    @Operation(
        summary = "Get aggregated pre-battle preparation state",
        description = "Read-only parallel aggregation of collection monsters with upgrade quotes and applicable potions, current active team and validity, active encounter status, locked wild opponent preview, and current coin balance (US-14..US-20).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Aggregated pre-battle preparation state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = GamePreparationResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or upstream ownership violation",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "405",
                description = "HTTP method not allowed (METHOD_NOT_ALLOWED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "502",
                description = "Required upstream service returned an invalid or failed response (UPSTREAM_BAD_GATEWAY)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Required upstream service is temporarily unavailable (UPSTREAM_UNAVAILABLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "504",
                description = "Required upstream service or screen budget timed out (UPSTREAM_TIMEOUT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getPreparation(): Uni<GamePreparationResponse> {
        val playerId = playerResolver.requirePlayerId()
        val correlationId = currentCorrelationId()
        return getGamePreparation.execute(
            GetGamePreparationQuery(
                playerId = playerId,
                correlationId = correlationId,
            ),
        ).map(GameBffRestMapper::toResponse)
    }

    @GET
    @Path("/{resource:.*}")
    @Produces(PROBLEM_JSON)
    @Operation(
        summary = "Unmatched Game BFF route placeholder",
        description = "Authenticated GET requests to unknown sub-paths under /api/v1/game return 404 Problem Details, and non-GET requests return 405 METHOD_NOT_ALLOWED.",
        hidden = true,
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or disallowed audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Requested Game BFF route does not exist (RESOURCE_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "405",
                description = "HTTP method not allowed (METHOD_NOT_ALLOWED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun unavailableRoute(
        @Parameter(description = "Requested sub-path under /api/v1/game", required = true)
        @PathParam("resource") resource: String,
    ): Nothing = throw NotFoundException()

    private fun currentCorrelationId(): String =
        requestContext.getProperty(CorrelationIdFilter.CORRELATION_KEY)?.toString().orEmpty()
}
