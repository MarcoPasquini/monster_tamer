package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.SaveTeamRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.collection.adapter.inbound.rest.mapper.CollectionRestMapper
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.usecase.GetCurrentTeamUseCase
import it.uni.monstertamer.collection.application.usecase.SaveTeamUseCase
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/teams")
@Authenticated
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Team", description = "Public authenticated active-team management endpoints")
@SecurityRequirement(name = "bearerAuth")
class TeamResource(
    private val jsonWebToken: JsonWebToken,
    private val getCurrentTeam: GetCurrentTeamUseCase,
    private val saveTeam: SaveTeamUseCase,
) {
    @GET
    @Path("/current")
    @Operation(
        summary = "Get current active team",
        description = "Returns the authenticated player's current team, slot order, optimistic version, and encounter validity. Requires game:read scope.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Current active team state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = TeamResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:read scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getCurrentTeam(): TeamResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        return CollectionRestMapper.toResponse(getCurrentTeam.execute(GetCurrentTeamQuery(playerId)))
    }

    @PUT
    @Path("/current")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Replace current active team",
        description = "Replaces the authenticated player's active team with 1-3 distinct, living, owned monsters. Requires game:write scope.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Updated active team state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = TeamResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed request body or invalid UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:write scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Optimistic team version mismatch (TEAM_VERSION_CONFLICT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Team composition violates domain rules (TEAM_EMPTY, TEAM_TOO_LARGE, TEAM_DUPLICATE_MONSTER, TEAM_MONSTER_NOT_FOUND, TEAM_MONSTER_INELIGIBLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun saveCurrentTeam(@Valid request: SaveTeamRequest): TeamResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val command = CollectionRestMapper.toSaveTeamCommand(playerId, request)
        return CollectionRestMapper.toResponse(saveTeam.execute(command))
    }
}
