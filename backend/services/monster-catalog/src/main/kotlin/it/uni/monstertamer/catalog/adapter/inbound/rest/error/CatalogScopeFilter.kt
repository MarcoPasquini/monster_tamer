package it.uni.monstertamer.catalog.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.jwt.JsonWebToken

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class CatalogScopeFilter(
    private val jsonWebToken: JsonWebToken,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        if (!requestContext.uriInfo.path.startsWith("/api/v1/catalog")) {
            return
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if ("game:read" !in scopes) {
            throw ForbiddenException("The access token does not contain the game:read scope")
        }
    }
}
