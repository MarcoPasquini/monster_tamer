package it.uni.monstertamer.bff.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path

@Path("/api/v1/game")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
class GameResource {
    @GET
    @Path("/{resource:.*}")
    fun unavailableRoute(): Nothing = throw NotFoundException()
}
