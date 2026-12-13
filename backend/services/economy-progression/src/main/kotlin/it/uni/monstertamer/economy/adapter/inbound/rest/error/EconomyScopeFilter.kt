package it.uni.monstertamer.economy.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.jwt.JsonWebToken

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class EconomyScopeFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(name = "iam.jwt.audience", defaultValue = "monster-tamer-api")
    private val userAudience: String,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val normalizedPath = "/" + requestContext.uriInfo.path.trimStart('/')
        if (normalizedPath != ECONOMY_PATH && !normalizedPath.startsWith("$ECONOMY_PATH/")) {
            return
        }

        val audiences = jsonWebToken.audience.orEmpty()
        if (userAudience !in audiences) {
            throw ForbiddenException("The access token is not authorized for public economy routes")
        }

        val requiredScope = when (requestContext.method.uppercase()) {
            "GET", "HEAD" -> "game:read"
            "POST", "PUT", "PATCH", "DELETE" -> "game:write"
            else -> return
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if (requiredScope !in scopes) {
            throw InsufficientScopeException(requiredScope)
        }
    }

    companion object {
        private const val ECONOMY_PATH = "/api/v1/economy"
    }
}
