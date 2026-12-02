package it.uni.monstertamer.bff.adapter.inbound.rest

import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path

@Path("/api")
class ApiFallbackResource {
    @GET
    @Path("/{resource:.*}")
    fun notFound(): Nothing = throw NotFoundException()
}
