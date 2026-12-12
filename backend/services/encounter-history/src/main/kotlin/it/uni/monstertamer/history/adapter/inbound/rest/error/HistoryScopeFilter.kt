package it.uni.monstertamer.history.adapter.inbound.rest.error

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
class HistoryScopeFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(name = "iam.jwt.audience", defaultValue = "monster-tamer-api")
    private val userAudience: String,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val rawPath = requestContext.uriInfo.path
        val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        if (!path.startsWith(HISTORY_PREFIX)) {
            return
        }
        val audiences = jsonWebToken.audience.orEmpty()
        if (userAudience !in audiences) {
            throw ForbiddenException("The access token is not authorized for public history routes")
        }
        val method = requestContext.method.uppercase()
        if (method != "GET" && method != "HEAD") {
            return
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if (REQUIRED_READ_SCOPE !in scopes) {
            throw InsufficientScopeException(REQUIRED_READ_SCOPE)
        }
    }

    companion object {
        private const val HISTORY_PREFIX = "/api/v1/history"
        private const val REQUIRED_READ_SCOPE = "game:read"
    }
}
