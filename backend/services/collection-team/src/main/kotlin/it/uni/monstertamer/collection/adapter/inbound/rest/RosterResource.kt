package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.OwnedMonsterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.RosterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.collection.adapter.inbound.rest.mapper.CollectionRestMapper
import it.uni.monstertamer.collection.application.command.RecoverKnockedDownMonsterCommand
import it.uni.monstertamer.collection.application.query.GetOwnedMonsterQuery
import it.uni.monstertamer.collection.application.query.ListOwnedMonstersQuery
import it.uni.monstertamer.collection.application.usecase.GetOwnedMonsterUseCase
import it.uni.monstertamer.collection.application.usecase.ListOwnedMonstersUseCase
import it.uni.monstertamer.collection.application.usecase.RecoverKnockedDownMonsterUseCase
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import jakarta.ws.rs.GET
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/roster")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Roster", description = "Public authenticated player roster and monster recovery endpoints")
@SecurityRequirement(name = "bearerAuth")
class RosterResource(
    private val jsonWebToken: JsonWebToken,
    private val listOwnedMonsters: ListOwnedMonstersUseCase,
    private val getOwnedMonster: GetOwnedMonsterUseCase,
    private val recoverKnockedDownMonster: RecoverKnockedDownMonsterUseCase,
) {
    @GET
    @Path("/monsters")
    @Operation(
        summary = "List owned monsters",
        description = "Lists monsters owned by the authenticated player with optional status and team-membership filters. Requires game:read scope.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Authenticated player's monster roster",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = RosterResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid filter parameter",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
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
    fun listMonsters(
        @Parameter(description = "Optional status filter (AVAILABLE or KNOCKED_DOWN)", required = false)
        @QueryParam("status") status: String? = null,
        @Parameter(description = "Optional filter for team membership", required = false)
        @QueryParam("inTeam") inTeam: Boolean? = null,
    ): RosterResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val parsedStatus = status?.takeIf { it.isNotBlank() }?.let { MonsterStatus.parse(it, "status") }
        return CollectionRestMapper.toResponse(
            listOwnedMonsters.execute(
                ListOwnedMonstersQuery(
                    playerId = playerId,
                    status = parsedStatus,
                    inTeam = inTeam,
                ),
            ),
        )
    }

    @GET
    @Path("/monsters/{ownedMonsterId}")
    @Operation(
        summary = "Get owned monster details",
        description = "Returns a single monster owned by the authenticated player with scaled stats and abilities. Requires game:read scope.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Owned monster details",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = OwnedMonsterResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid ownedMonsterId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:read scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getMonster(
        @Parameter(description = "Owned monster UUID", required = true)
        @PathParam("ownedMonsterId") ownedMonsterId: String,
    ): OwnedMonsterResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val monsterId = CollectionRestMapper.parseUuid(ownedMonsterId, "ownedMonsterId")
        return CollectionRestMapper.toResponse(
            getOwnedMonster.execute(GetOwnedMonsterQuery(playerId = playerId, ownedMonsterId = monsterId)),
        )
    }

    @POST
    @Path("/monsters/{ownedMonsterId}/recover")
    @Operation(
        summary = "Recover knocked-down monster",
        description = "Explicitly recovers a knocked-down monster once its rest deadline has elapsed. Requires game:write scope.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Recovered monster state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = OwnedMonsterResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid ownedMonsterId UUID",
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
                responseCode = "404",
                description = "Owned monster not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Monster knockdown rest period has not yet elapsed (MONSTER_STILL_RESTING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun recoverMonster(
        @Parameter(description = "Owned monster UUID", required = true)
        @PathParam("ownedMonsterId") ownedMonsterId: String,
    ): OwnedMonsterResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val monsterId = CollectionRestMapper.parseUuid(ownedMonsterId, "ownedMonsterId")
        return CollectionRestMapper.toResponse(
            recoverKnockedDownMonster.execute(
                RecoverKnockedDownMonsterCommand(playerId = playerId, ownedMonsterId = monsterId),
            ),
        )
    }
}
