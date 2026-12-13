package it.uni.monstertamer.profile.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.jwt.JsonWebToken

class InsufficientScopeException(
    val requiredScope: String,
) : ForbiddenException("The $requiredScope scope is required")

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class ProfileScopeFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(name = "iam.jwt.audience", defaultValue = "monster-tamer-api")
    private val userAudience: String,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val rawPath = requestContext.uriInfo.path
        val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        if (!path.startsWith(PLAYERS_PREFIX) && !path.startsWith(FRIENDS_PREFIX)) {
            return
        }
        val audiences = jsonWebToken.audience.orEmpty()
        if (userAudience !in audiences) {
            throw ForbiddenException("The access token is not authorized for public player profile routes")
        }
        val requiredScope = when (requestContext.method.uppercase()) {
            "GET", "HEAD" -> READ_SCOPE
            "POST", "PUT", "PATCH", "DELETE" -> WRITE_SCOPE
            else -> return
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if (requiredScope !in scopes) {
            throw InsufficientScopeException(requiredScope)
        }
    }

    companion object {
        private const val PLAYERS_PREFIX = "/api/v1/players"
        private const val FRIENDS_PREFIX = "/api/v1/friends"
        private const val READ_SCOPE = "game:read"
        private const val WRITE_SCOPE = "game:write"
    }
}
