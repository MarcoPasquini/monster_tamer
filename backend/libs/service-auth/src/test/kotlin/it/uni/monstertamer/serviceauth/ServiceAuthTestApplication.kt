package it.uni.monstertamer.serviceauth

import io.quarkus.oidc.client.filter.OidcClientFilter
import io.quarkus.oidc.token.propagation.common.AccessToken
import io.quarkus.security.Authenticated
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
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

@Path("/test/internal")
@Authenticated
@RequireServiceClient(
    audience = "collection-team-internal",
    scope = "encounter-consequences:apply",
    clients = ["economy-progression"],
)
class InternalTestResource(
    private val token: JsonWebToken,
) {
    @GET
    @Produces(MediaType.TEXT_PLAIN)
    fun get(): String = token.getClaim("client_id")
}

@Path("/test/user-context")
@Authenticated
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
        val scopes = scope ?: "encounter-consequences:apply"
        val token = ServiceAuthTestTokens.token(scope = scopes)
        return Response.ok(
            """{"access_token":"$token","token_type":"Bearer","expires_in":300,"scope":"$scopes"}""",
        ).build()
    }

    private fun expectedAuthorization(): String {
        val credentials = "economy-progression:${ServiceAuthTestTokens.CLIENT_SECRET}"
        return "Basic " + Base64.getEncoder().encodeToString(credentials.toByteArray(Charsets.UTF_8))
    }

    companion object {
        val requests = AtomicInteger()
    }
}
