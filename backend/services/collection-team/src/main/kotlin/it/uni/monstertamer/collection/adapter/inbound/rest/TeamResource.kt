package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.SaveTeamRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.mapper.CollectionRestMapper
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.usecase.GetCurrentTeamUseCase
import it.uni.monstertamer.collection.application.usecase.SaveTeamUseCase
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.PUT
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken

@Path("/api/v1/teams")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
class TeamResource(
    private val jsonWebToken: JsonWebToken,
    private val getCurrentTeam: GetCurrentTeamUseCase,
    private val saveTeam: SaveTeamUseCase,
) {
    @GET
    @Path("/current")
    fun getCurrentTeam(): TeamResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        return CollectionRestMapper.toResponse(getCurrentTeam.execute(GetCurrentTeamQuery(playerId)))
    }

    @PUT
    @Path("/current")
    @Consumes(MediaType.APPLICATION_JSON)
    fun saveCurrentTeam(@Valid request: SaveTeamRequest): TeamResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val command = CollectionRestMapper.toSaveTeamCommand(playerId, request)
        return CollectionRestMapper.toResponse(saveTeam.execute(command))
    }
}
