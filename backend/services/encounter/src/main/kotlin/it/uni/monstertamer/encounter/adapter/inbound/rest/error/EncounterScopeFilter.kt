package it.uni.monstertamer.encounter.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.jwt.JsonWebToken

class InsufficientScopeException(
    val requiredScope: String,
) : ForbiddenException("The $requiredScope scope is required")

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class EncounterScopeFilter(
    private val jsonWebToken: JsonWebToken,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val rawPath = requestContext.uriInfo.path
        val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        val requiredScopes = requiredScopesFor(path, requestContext.method)
        if (requiredScopes.isEmpty()) {
            return
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        for (required in requiredScopes) {
            if (required !in scopes) {
                throw InsufficientScopeException(required)
            }
        }
    }

    private fun requiredScopesFor(path: String, method: String): List<String> = when {
        !path.startsWith("/api/v1/encounters") -> emptyList()
        method == "GET" || method == "HEAD" -> listOf("game:read")
        path == "/api/v1/encounters/options" || path == "/api/v1/encounters" ->
            listOf("game:write", "game:read")
        else -> listOf("game:write")
    }
}
