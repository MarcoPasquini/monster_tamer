package it.uni.monstertamer.serviceauth

import io.quarkus.oidc.client.filter.OidcClientFilter
import io.quarkus.oidc.token.propagation.common.AccessToken
import io.quarkus.security.Authenticated
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.FormParam
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

@Path("/test/internal")
@Authenticated
@RequireServiceClient(
    audience = "collection-team-internal",
    scope = "collection:write",
    clients = ["economy-progression"],
)
class InternalTestResource(
    private val token: JsonWebToken,
) {
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    fun get(): String = JwtClaims.clientId(token).orEmpty()

    @GET
    @Path("/catalog")
    @RequireServiceClient(
        audience = "monster-catalog-internal",
        scope = "catalog:read",
        clients = ["collection-team"],
    )
    @Produces(MediaType.TEXT_PLAIN)
    fun catalog(): String = JwtClaims.clientId(token).orEmpty()

    @GET
    @Path("/collection-read")
    @RequireServiceClient(
        audience = "collection-team-internal",
        scope = "collection:read",
        clients = ["economy-progression", "encounter"],
    )
    @Produces(MediaType.TEXT_PLAIN)
    fun collectionRead(): String = JwtClaims.clientId(token).orEmpty()

    @GET
    @Path("/collection-write")
    @RequireServiceClient(
        audience = "collection-team-internal",
        scope = "collection:write",
        clients = ["economy-progression", "player-profile"],
    )
    @Produces(MediaType.TEXT_PLAIN)
    fun collectionWrite(): String = JwtClaims.clientId(token).orEmpty()

    @GET
    @Path("/economy")
    @RequireServiceClient(
        audience = "economy-progression-internal",
        scope = "economy:write",
        clients = ["player-profile"],
    )
    @Produces(MediaType.TEXT_PLAIN)
    fun economy(): String = JwtClaims.clientId(token).orEmpty()
}

@Path("/test/game")
@Authenticated
@RequireGameAccess
class GameAccessTestResource(
    private val playerResolver: AuthenticatedPlayerResolver,
) {
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    fun read(): String {
        val player = playerResolver.requirePlayer()
        return "${player.playerId}|${player.username.orEmpty()}"
    }

    @POST
    @Produces(MediaType.TEXT_PLAIN)
    fun write(): String = playerResolver.requirePlayerId().toString()

    @POST
    @Path("/both-scopes")
    @RequireGameAccess(AuthConstants.SCOPE_GAME_WRITE, AuthConstants.SCOPE_GAME_READ)
    @Produces(MediaType.TEXT_PLAIN)
    fun writeAndRead(): String = playerResolver.requirePlayerId().toString()
}

@Path("/test/user-context")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
class UserContextTestResource(
    private val token: JsonWebToken,
) {
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    fun get(): String = token.rawToken
}

@Path("/test/outbound")
class OutboundTestResource(
    @RestClient private val serviceClient: ServiceTestClient,
    @RestClient private val userClient: UserTestClient,
) {
    @GET
    @Path("/service")
    @Produces(MediaType.TEXT_PLAIN)
    fun service(): String = serviceClient.call()

    @GET
    @Path("/user")
    @Authenticated
    @RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
    @Produces(MediaType.TEXT_PLAIN)
    fun user(): String = userClient.call()
}

@RegisterRestClient(configKey = "test-internal")
@OidcClientFilter
@Path("/test/internal")
interface ServiceTestClient {
    @GET
    fun call(): String
}

@RegisterRestClient(configKey = "test-internal")
@AccessToken
@Path("/test/user-context")
interface UserTestClient {
    @GET
    fun call(): String
}

@Provider
class TestInsufficientScopeExceptionMapper : ExceptionMapper<InsufficientScopeException> {
    override fun toResponse(exception: InsufficientScopeException): Response = Response.status(Response.Status.FORBIDDEN)
        .header("WWW-Authenticate", "Bearer error=\"insufficient_scope\", scope=\"${exception.requiredScope}\"")
        .entity("INSUFFICIENT_SCOPE:${exception.requiredScope}")
        .type(MediaType.TEXT_PLAIN)
        .build()
}

@Path("/test/oauth/token")
class OAuthTestResource {
    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    fun token(
        @HeaderParam(HttpHeaders.AUTHORIZATION) authorization: String?,
        @FormParam("grant_type") grantType: String?,
        @FormParam("scope") scope: String?,
    ): Response {
        if (grantType != "client_credentials" || authorization != expectedAuthorization()) {
            return Response.status(Response.Status.UNAUTHORIZED).build()
        }
        requests.incrementAndGet()
        val scopes = scope ?: "collection:read collection:write"
        val token = KeycloakTestTokens.serviceToken(
            clientId = "economy-progression",
            audience = "collection-team-internal",
            scope = scopes,
        )
        return Response.ok(
            """{"access_token":"$token","token_type":"Bearer","expires_in":300,"scope":"$scopes"}""",
        ).build()
    }

    private fun expectedAuthorization(): String {
        val credentials = "economy-progression:${ServiceAuthTestProfile.CLIENT_SECRET}"
        return "Basic " + Base64.getEncoder().encodeToString(credentials.toByteArray(Charsets.UTF_8))
    }

    companion object {
        val requests = AtomicInteger()
    }
}
