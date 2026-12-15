package it.uni.monstertamer.bff.adapter.inbound.rest

import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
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
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api")
@Produces(PROBLEM_JSON)
@Tag(name = "API Fallback", description = "Problem Details fallback handler for unmapped /api paths")
class ApiFallbackResource {
    @GET
    @Path("/{resource:.*}")
    @Operation(
        summary = "Fallback handler for unknown API paths",
        description = "Returns RFC 9457 Problem Details (404 RESOURCE_NOT_FOUND for GET, 405 METHOD_NOT_ALLOWED for other HTTP methods).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "404",
                description = "Requested API resource does not exist (RESOURCE_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "405",
                description = "HTTP method not allowed (METHOD_NOT_ALLOWED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun notFound(
        @Parameter(description = "Unknown sub-path under /api", required = true)
        @PathParam("resource") resource: String,
    ): Nothing = throw NotFoundException()
}
