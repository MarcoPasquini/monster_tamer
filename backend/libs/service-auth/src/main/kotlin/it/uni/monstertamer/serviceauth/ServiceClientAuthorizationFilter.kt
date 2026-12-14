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
import org.eclipse.microprofile.jwt.JsonWebToken

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class ServiceClientAuthorizationFilter(
    private val jsonWebToken: JsonWebToken,
) : ContainerRequestFilter {
    @Context
    lateinit var resourceInfo: ResourceInfo

    override fun filter(requestContext: ContainerRequestContext) {
        val methodRequirement = resourceInfo.resourceMethod?.getAnnotation(RequireServiceClient::class.java)
        val methodHasGameAccess = resourceInfo.resourceMethod?.isAnnotationPresent(RequireGameAccess::class.java) == true
        if (methodRequirement != null && methodHasGameAccess) {
            error("Endpoint method cannot declare both @RequireServiceClient and @RequireGameAccess")
        }
        val requirement = methodRequirement
            ?: if (methodHasGameAccess) {
                null
            } else {
                resourceInfo.resourceClass?.getAnnotation(RequireServiceClient::class.java)
            }
            ?: return

        if (jsonWebToken.subject.isNullOrBlank()) {
            throw NotAuthorizedException(AuthConstants.BEARER_REALM_CHALLENGE)
        }
        val scopes = JwtClaims.scopes(jsonWebToken)
        val clientId = JwtClaims.clientId(jsonWebToken)
        val authorized = requirement.audience in jsonWebToken.audience.orEmpty() &&
            requirement.scope in scopes &&
            (requirement.clients.isEmpty() || (clientId != null && clientId in requirement.clients))
        if (!authorized) {
            throw ForbiddenException("The access token does not authorize this service operation")
        }
    }
}
