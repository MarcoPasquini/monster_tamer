package it.uni.monstertamer.encounter.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ActiveEncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionLogResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterOptionsResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ExecuteActionRequest
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.StartEncounterRequest
import it.uni.monstertamer.encounter.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.encounter.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.encounter.adapter.inbound.rest.mapper.EncounterRestMapper
import it.uni.monstertamer.encounter.application.command.GenerateEncounterOptionsCommand
import it.uni.monstertamer.encounter.application.query.GetActiveEncounterQuery
import it.uni.monstertamer.encounter.application.query.GetEncounterByIdQuery
import it.uni.monstertamer.encounter.application.query.ListEncounterActionsQuery
import it.uni.monstertamer.encounter.application.usecase.ExecuteEncounterActionUseCase
import it.uni.monstertamer.encounter.application.usecase.GenerateEncounterOptionsUseCase
import it.uni.monstertamer.encounter.application.usecase.GetActiveEncounterUseCase
import it.uni.monstertamer.encounter.application.usecase.GetEncounterByIdUseCase
import it.uni.monstertamer.encounter.application.usecase.ListEncounterActionsUseCase
import it.uni.monstertamer.encounter.application.usecase.StartEncounterUseCase
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/encounters")
@Authenticated
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Encounters", description = "Locked opponent preview, active battle state, and authoritative combat actions")
@SecurityRequirement(name = "bearerAuth")
class EncounterResource(
    private val jsonWebToken: JsonWebToken,
    private val generateEncounterOptions: GenerateEncounterOptionsUseCase,
    private val startEncounter: StartEncounterUseCase,
    private val getActiveEncounter: GetActiveEncounterUseCase,
    private val getEncounterById: GetEncounterByIdUseCase,
    private val executeEncounterAction: ExecuteEncounterActionUseCase,
    private val listEncounterActions: ListEncounterActionsUseCase,
) {
    @POST
    @Path("/options")
    @RequireGameAccess(AuthConstants.SCOPE_GAME_WRITE, AuthConstants.SCOPE_GAME_READ)
    @Operation(
        summary = "Generate locked wild encounter opponent preview",
        description = "Validates the caller's active team via Collection & Team and returns one locked wild opponent preview bound to the current team version and levels.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Locked opponent preview generated (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterOptionsResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid Idempotency-Key (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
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
                responseCode = "409",
                description = "Active encounter already exists, preview species unavailable, previous encounter settlement still pending (ENCOUNTER_SETTLEMENT_PENDING), or Idempotency-Key reused",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Active team invalid, empty, or all monsters knocked down",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog or Collection & Team service unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun generateOptions(
        @Parameter(
            name = "Idempotency-Key",
            description = "Optional idempotency key for safe retries",
            required = false,
            schema = Schema(type = SchemaType.STRING),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String? = null,
    ): EncounterOptionsResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val result = generateEncounterOptions.execute(
            GenerateEncounterOptionsCommand(playerId = playerId, idempotencyKey = idempotencyKey),
        )
        return EncounterRestMapper.toResponse(result)
    }

    @POST
    @RequireGameAccess(AuthConstants.SCOPE_GAME_WRITE, AuthConstants.SCOPE_GAME_READ)
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Start an encounter from a locked opponent preview",
        description = "Starts an authoritative 1v1 battle against the previewed wild opponent after verifying the active team has not changed.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "201",
                description = "Encounter created and active",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON,
                        schema = Schema(implementation = EncounterResponse::class),
                    ),
                ],
            ),
            APIResponse(
                responseCode = "400",
                description = "Missing Idempotency-Key, malformed request, or validation error",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Option set not found (OPTION_SET_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Active encounter exists, team changed since preview, option set already used, preview species unavailable, previous encounter settlement still pending (ENCOUNTER_SETTLEMENT_PENDING), or Idempotency-Key reused",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Active team invalid or species mismatch",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog or Collection & Team service unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun start(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key preventing duplicate encounter starts",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: StartEncounterRequest?,
    ): Response {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val command = EncounterRestMapper.toStartCommand(playerId, idempotencyKey, request)
        val result = startEncounter.execute(command)
        return Response.status(Response.Status.CREATED)
            .entity(EncounterRestMapper.toResponse(result))
            .build()
    }

    @GET
    @Path("/active")
    @Operation(
        summary = "Get active encounter for reconnect",
        description = "Returns the authenticated player's currently active encounter (active=true) or active=false if none is in progress.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Active encounter check result",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = ActiveEncounterResponse::class))],
            ),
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
        ],
    )
    fun getActive(): ActiveEncounterResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        return EncounterRestMapper.toResponse(
            getActiveEncounter.execute(GetActiveEncounterQuery(playerId = playerId)),
        )
    }

    @GET
    @Path("/{encounterId}")
    @Operation(
        summary = "Get encounter state by ID",
        description = "Returns full encounter state, HP values, active monster, and immediate completion summary when finished.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Encounter state",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed encounterId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Encounter not found (ENCOUNTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getById(
        @Parameter(description = "Encounter UUID", required = true, schema = Schema(format = "uuid"))
        @PathParam("encounterId") encounterId: String,
    ): EncounterResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val parsedId = EncounterRestMapper.parseUuid(encounterId, "encounterId")
        return EncounterRestMapper.toResponse(
            getEncounterById.execute(GetEncounterByIdQuery(playerId = playerId, encounterId = parsedId)),
        )
    }

    @POST
    @Path("/{encounterId}/actions")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Execute an authoritative encounter turn action",
        description = "Applies ATTACK, SWITCH, or FLIGHT using optimistic locking (expectedVersion) and commandId idempotency.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Action executed (or replayed idempotently by commandId)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterActionResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed request or validation error",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Encounter not found (ENCOUNTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "ENCOUNTER_VERSION_CONFLICT, ENCOUNTER_NOT_ACTIVE, COMMAND_ID_REUSED, or IDEMPOTENCY_KEY_REUSED",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Action invalid for current encounter phase or monster state",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun executeAction(
        @Parameter(description = "Encounter UUID", required = true, schema = Schema(format = "uuid"))
        @PathParam("encounterId") encounterId: String,
        @Parameter(
            name = "Idempotency-Key",
            description = "Optional idempotency key paired with commandId",
            required = false,
            schema = Schema(type = SchemaType.STRING),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String? = null,
        @Valid request: ExecuteActionRequest?,
    ): EncounterActionResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val command = EncounterRestMapper.toExecuteActionCommand(playerId, encounterId, idempotencyKey, request)
        return EncounterRestMapper.toResponse(executeEncounterAction.execute(command))
    }

    @GET
    @Path("/{encounterId}/actions")
    @Operation(
        summary = "List recorded actions for an encounter",
        description = "Returns the chronological action log for the encounter owned by the authenticated player.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Ordered action log for the encounter",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterActionLogResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed encounterId UUID (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope, disallowed audience, or OWNERSHIP_VIOLATION",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Encounter not found (ENCOUNTER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun listActions(
        @Parameter(description = "Encounter UUID", required = true, schema = Schema(format = "uuid"))
        @PathParam("encounterId") encounterId: String,
    ): EncounterActionLogResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val parsedId = EncounterRestMapper.parseUuid(encounterId, "encounterId")
        return EncounterRestMapper.toResponse(
            listEncounterActions.execute(ListEncounterActionsQuery(playerId = playerId, encounterId = parsedId)),
        )
    }
}
