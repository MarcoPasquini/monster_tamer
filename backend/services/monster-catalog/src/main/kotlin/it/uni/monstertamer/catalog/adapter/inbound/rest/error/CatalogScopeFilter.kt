package it.uni.monstertamer.catalog.adapter.inbound.rest.error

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
) : ForbiddenException("The access token does not contain the $requiredScope scope")

@Provider
@ApplicationScoped
@Priority(Priorities.AUTHORIZATION)
class CatalogScopeFilter(
    private val jsonWebToken: JsonWebToken,
    @ConfigProperty(name = "iam.jwt.audience", defaultValue = "monster-tamer-api")
    private val userAudience: String,
) : ContainerRequestFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val normalizedPath = "/" + requestContext.uriInfo.path.trimStart('/')
        val isPublicAssetRoute = !normalizedPath.contains("..") &&
            (normalizedPath == "/api/v1/catalog/assets" || normalizedPath.startsWith("/api/v1/catalog/assets/"))
        if (!normalizedPath.startsWith("/api/v1/catalog") || isPublicAssetRoute) {
            return
        }
        val audiences = jsonWebToken.audience.orEmpty()
        if (userAudience !in audiences) {
            throw ForbiddenException("The access token is not authorized for public catalog routes")
        }
        val scopes = jsonWebToken.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        if ("game:read" !in scopes) {
            throw InsufficientScopeException("game:read")
        }
    }
}
