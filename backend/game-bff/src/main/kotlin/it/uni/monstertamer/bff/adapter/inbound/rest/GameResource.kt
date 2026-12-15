package it.uni.monstertamer.bff.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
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
@Produces(PROBLEM_JSON)
@Tag(name = "Game BFF", description = "Authenticated Game BFF baseline routes (screen aggregation endpoints remain planned)")
@SecurityRequirement(name = "bearerAuth")
class GameResource {
    @GET
    @Path("/{resource:.*}")
    @Operation(
        summary = "Unimplemented Game BFF route placeholder",
        description = "Game BFF screen aggregation is not yet implemented; authenticated GET requests under /api/v1/game return 404 Problem Details, and non-GET requests return 405 METHOD_NOT_ALLOWED.",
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
                description = "Game BFF route not implemented yet (RESOURCE_NOT_FOUND)",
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
}
