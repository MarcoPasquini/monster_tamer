package it.uni.monstertamer.serviceauth

import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ForbiddenException
import jakarta.ws.rs.NotAuthorizedException
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.container.ResourceInfo
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.jwt.JsonWebToken

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class GameAccessAuthorizationFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(
        name = "monstertamer.auth.user-audience",
        defaultValue = AuthConstants.DEFAULT_USER_AUDIENCE,
    )
    private val userAudience: String,
) : ContainerRequestFilter {
    @Context
    lateinit var resourceInfo: ResourceInfo

    override fun filter(requestContext: ContainerRequestContext) {
        val methodRequirement = resourceInfo.resourceMethod?.getAnnotation(RequireGameAccess::class.java)
        val methodHasServiceClient =
            resourceInfo.resourceMethod?.isAnnotationPresent(RequireServiceClient::class.java) == true
        if (methodRequirement != null && methodHasServiceClient) {
            error("Endpoint method cannot declare both @RequireGameAccess and @RequireServiceClient")
        }
        val requirement = methodRequirement
            ?: if (methodHasServiceClient) {
                null
            } else {
                resourceInfo.resourceClass?.getAnnotation(RequireGameAccess::class.java)
            }
            ?: return

        if (jsonWebToken.subject.isNullOrBlank()) {
            throw NotAuthorizedException(AuthConstants.BEARER_REALM_CHALLENGE)
        }
        if (userAudience !in jsonWebToken.audience.orEmpty()) {
            throw ForbiddenException("The access token is not authorized for public player routes")
        }

        val requiredScopes = resolveRequiredScopes(requirement, requestContext.method)
        val grantedScopes = JwtClaims.scopes(jsonWebToken)
        for (requiredScope in requiredScopes) {
            if (requiredScope !in grantedScopes) {
                throw InsufficientScopeException(requiredScope)
            }
        }
    }

    private fun resolveRequiredScopes(requirement: RequireGameAccess, method: String): List<String> {
        if (requirement.scopes.isNotEmpty()) {
            return requirement.scopes.toList()
        }
        return when (method.uppercase()) {
            "GET", "HEAD" -> listOf(AuthConstants.SCOPE_GAME_READ)
            "POST", "PUT", "PATCH", "DELETE" -> listOf(AuthConstants.SCOPE_GAME_WRITE)
            else -> emptyList()
        }
    }
}
