package it.uni.monstertamer.collection.adapter.inbound.rest.error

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
class CollectionScopeFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(name = "iam.jwt.audience", defaultValue = "monster-tamer-api")
    private val userAudience: String,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val rawPath = requestContext.uriInfo.path
        val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        val requiredScope = requiredPublicScopeFor(path, requestContext.method) ?: return
        val audiences = jsonWebToken.audience.orEmpty()
        if (userAudience !in audiences) {
            throw ForbiddenException("The access token is not authorized for public collection routes")
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if (requiredScope !in scopes) {
            throw InsufficientScopeException(requiredScope)
        }
    }

    private fun requiredPublicScopeFor(path: String, method: String): String? = when {
        path.startsWith("/api/v1/roster") || path.startsWith("/api/v1/teams") -> {
            if (method == "GET" || method == "HEAD") "game:read" else "game:write"
        }
        else -> null
    }
}
