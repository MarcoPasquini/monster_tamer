package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.OwnedMonsterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.RosterResponse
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
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter

@Path("/api/v1/roster")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
class RosterResource(
    private val jsonWebToken: JsonWebToken,
    private val listOwnedMonsters: ListOwnedMonstersUseCase,
    private val getOwnedMonster: GetOwnedMonsterUseCase,
    private val recoverKnockedDownMonster: RecoverKnockedDownMonsterUseCase,
) {
    @GET
    @Path("/monsters")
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
    fun getMonster(@PathParam("ownedMonsterId") ownedMonsterId: String): OwnedMonsterResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val monsterId = CollectionRestMapper.parseUuid(ownedMonsterId, "ownedMonsterId")
        return CollectionRestMapper.toResponse(
            getOwnedMonster.execute(GetOwnedMonsterQuery(playerId = playerId, ownedMonsterId = monsterId)),
        )
    }

    @POST
    @Path("/monsters/{ownedMonsterId}/recover")
    fun recoverMonster(@PathParam("ownedMonsterId") ownedMonsterId: String): OwnedMonsterResponse {
        val playerId = CollectionRestMapper.authenticatedPlayerId(jsonWebToken)
        val monsterId = CollectionRestMapper.parseUuid(ownedMonsterId, "ownedMonsterId")
        return CollectionRestMapper.toResponse(
            recoverKnockedDownMonster.execute(
                RecoverKnockedDownMonsterCommand(playerId = playerId, ownedMonsterId = monsterId),
            ),
        )
    }
}
