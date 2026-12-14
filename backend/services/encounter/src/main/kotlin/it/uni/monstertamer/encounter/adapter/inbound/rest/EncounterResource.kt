package it.uni.monstertamer.encounter.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ActiveEncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionLogResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterActionResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterOptionsResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.EncounterResponse
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.ExecuteActionRequest
import it.uni.monstertamer.encounter.adapter.inbound.rest.dto.StartEncounterRequest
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
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse

@Path("/api/v1/encounters")
@Authenticated
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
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
    fun generateOptions(
        @Parameter(description = "Optional idempotency key for safe retries", required = false)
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
    @APIResponse(
        responseCode = "201",
        description = "Created",
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON,
                schema = Schema(implementation = EncounterResponse::class),
            ),
        ],
    )
    fun start(
        @Parameter(description = "Required idempotency key preventing duplicate encounter starts", required = true)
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
    fun getActive(): ActiveEncounterResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        return EncounterRestMapper.toResponse(
            getActiveEncounter.execute(GetActiveEncounterQuery(playerId = playerId)),
        )
    }

    @GET
    @Path("/{encounterId}")
    fun getById(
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
    fun executeAction(
        @PathParam("encounterId") encounterId: String,
        @Parameter(description = "Optional idempotency key paired with commandId", required = false)
        @HeaderParam("Idempotency-Key") idempotencyKey: String? = null,
        @Valid request: ExecuteActionRequest?,
    ): EncounterActionResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val command = EncounterRestMapper.toExecuteActionCommand(playerId, encounterId, idempotencyKey, request)
        return EncounterRestMapper.toResponse(executeEncounterAction.execute(command))
    }

    @GET
    @Path("/{encounterId}/actions")
    fun listActions(
        @PathParam("encounterId") encounterId: String,
    ): EncounterActionLogResponse {
        val playerId = EncounterRestMapper.authenticatedPlayerId(jsonWebToken)
        val parsedId = EncounterRestMapper.parseUuid(encounterId, "encounterId")
        return EncounterRestMapper.toResponse(
            listEncounterActions.execute(ListEncounterActionsQuery(playerId = playerId, encounterId = parsedId)),
        )
    }
}
