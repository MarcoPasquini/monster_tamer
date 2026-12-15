package it.uni.monstertamer.history.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.history.adapter.inbound.rest.dto.EncounterHistoryDetailResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.EncounterHistoryListResponse
import it.uni.monstertamer.history.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.history.adapter.inbound.rest.mapper.EncounterHistoryRestMapper
import it.uni.monstertamer.history.application.query.GetEncounterHistoryEntryQuery
import it.uni.monstertamer.history.application.usecase.GetEncounterHistoryEntryUseCase
import it.uni.monstertamer.history.application.usecase.ListEncounterHistoryUseCase
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/history/encounters")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Encounter History", description = "Immutable settled encounter history for the authenticated player")
class EncounterHistoryResource(
    private val jsonWebToken: JsonWebToken,
    private val listEncounterHistory: ListEncounterHistoryUseCase,
    private val getEncounterHistoryEntry: GetEncounterHistoryEntryUseCase,
) {
    @GET
    @Operation(
        summary = "List settled encounters for the authenticated player",
        description = "Returns the authenticated player's immutable settled encounters ordered from most recent to oldest.",
    )
    @APIResponses(
        APIResponse(
            responseCode = "200",
            description = "Paginated list of settled encounter history entries",
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON,
                    schema = Schema(implementation = EncounterHistoryListResponse::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "400",
            description = "Invalid pagination or outcome filter parameter",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "401",
            description = "Missing, expired, or invalid JWT access token",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "403",
            description = "Missing game:read scope or disallowed token audience",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
    )
    fun list(
        @Parameter(
            description = "Maximum number of entries to return (1..100, default 20)",
            required = false,
            schema = Schema(type = SchemaType.INTEGER, minimum = "1", maximum = "100", defaultValue = "20"),
        )
        @QueryParam("limit") limit: String? = null,
        @Parameter(
            description = "Zero-based offset for pagination (>= 0, default 0)",
            required = false,
            schema = Schema(type = SchemaType.INTEGER, minimum = "0", defaultValue = "0"),
        )
        @QueryParam("offset") offset: String? = null,
        @Parameter(
            description = "Optional encounter outcome filter (VICTORY, DEFEAT, FLIGHT)",
            required = false,
            schema = Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"]),
        )
        @QueryParam("outcome") outcome: String? = null,
    ): EncounterHistoryListResponse {
        val playerId = EncounterHistoryRestMapper.authenticatedPlayerId(jsonWebToken)
        val query = EncounterHistoryRestMapper.toListQuery(
            playerId = playerId,
            limitRaw = limit,
            offsetRaw = offset,
            outcomeRaw = outcome,
        )
        return EncounterHistoryRestMapper.toListResponse(listEncounterHistory.execute(query))
    }

    @GET
    @Path("/{encounterId}")
    @Operation(
        summary = "Get settled encounter history details by encounter ID",
        description = "Returns immutable snapshots, final rewards, and actual monster consequences for one encounter owned by the authenticated player.",
    )
    @APIResponses(
        APIResponse(
            responseCode = "200",
            description = "Detailed immutable encounter history entry",
            content = [
                Content(
                    mediaType = MediaType.APPLICATION_JSON,
                    schema = Schema(implementation = EncounterHistoryDetailResponse::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "400",
            description = "Malformed encounterId UUID",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "401",
            description = "Missing, expired, or invalid JWT access token",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "403",
            description = "Entry belongs to another player or token lacks required scope/audience",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
        APIResponse(
            responseCode = "404",
            description = "Settled encounter history entry does not exist",
            content = [
                Content(
                    mediaType = "application/problem+json",
                    schema = Schema(implementation = ProblemDetails::class),
                ),
            ],
        ),
    )
    fun getByEncounterId(
        @Parameter(
            description = "UUID of the settled encounter",
            required = true,
            schema = Schema(format = "uuid"),
        )
        @PathParam("encounterId") encounterId: String,
    ): EncounterHistoryDetailResponse {
        val playerId = EncounterHistoryRestMapper.authenticatedPlayerId(jsonWebToken)
        val parsedEncounterId = EncounterHistoryRestMapper.parseUuid(encounterId, "encounterId")
        val entry = getEncounterHistoryEntry.execute(
            GetEncounterHistoryEntryQuery(
                playerId = playerId,
                encounterId = parsedEncounterId,
            ),
        )
        return EncounterHistoryRestMapper.toDetailResponse(entry)
    }
}
