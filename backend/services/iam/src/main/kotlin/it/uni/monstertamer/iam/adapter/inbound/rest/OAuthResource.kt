package it.uni.monstertamer.iam.adapter.inbound.rest

import it.uni.monstertamer.iam.adapter.inbound.rest.dto.OAuthErrorResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.TokenResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.error.ProblemResponses
import it.uni.monstertamer.iam.application.exception.OAuthAuthorizationException
import it.uni.monstertamer.iam.application.exception.OAuthTokenException
import it.uni.monstertamer.iam.application.usecase.AuthorizeAccountUseCase
import it.uni.monstertamer.iam.application.usecase.ExchangeAuthorizationCodeUseCase
import it.uni.monstertamer.iam.application.usecase.IssueServiceTokenUseCase
import it.uni.monstertamer.iam.application.usecase.RefreshAccessTokenUseCase
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.CookieParam
import jakarta.ws.rs.FormParam
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.HttpHeaders
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriBuilder
import jakarta.ws.rs.core.UriInfo
import java.util.Base64

@Path("/oauth2")
class OAuthResource(
    private val authorizeAccount: AuthorizeAccountUseCase,
    private val exchangeAuthorizationCode: ExchangeAuthorizationCodeUseCase,
    private val refreshAccessToken: RefreshAccessTokenUseCase,
    private val issueServiceToken: IssueServiceTokenUseCase,
) {
    @GET
    @Path("/authorize")
    fun authorize(
        @QueryParam("response_type") responseType: String?,
        @QueryParam("client_id") clientId: String?,
        @QueryParam("redirect_uri") redirectUri: String?,
        @QueryParam("state") state: String?,
        @QueryParam("scope") scope: String?,
        @QueryParam("code_challenge") codeChallenge: String?,
        @QueryParam("code_challenge_method") codeChallengeMethod: String?,
        @CookieParam(AuthResource.SESSION_COOKIE) sessionToken: String?,
        @Context uriInfo: UriInfo,
    ): Response {
        return try {
            val result = authorizeAccount.execute(
                responseType,
                clientId,
                redirectUri,
                state,
                scope,
                codeChallenge,
                codeChallengeMethod,
                sessionToken,
            )
            val location = UriBuilder.fromUri(result.redirectUri)
                .queryParam("code", result.code)
                .queryParam("state", result.state)
                .build()
            Response.status(Response.Status.FOUND).location(location).header("Cache-Control", "no-store").build()
        } catch (exception: OAuthAuthorizationException) {
            if (exception.redirectUri != null) {
                val location = UriBuilder.fromUri(exception.redirectUri)
                    .queryParam("error", exception.error)
                    .queryParam("error_description", exception.description)
                    .queryParam("state", exception.state)
                    .build()
                Response.status(Response.Status.FOUND).location(location).header("Cache-Control", "no-store").build()
            } else {
                ProblemResponses.response(
                    status = Response.Status.BAD_REQUEST,
                    code = exception.error.uppercase(),
                    title = "OAuth authorization failed",
                    detail = exception.description,
                    path = uriInfo.path,
                )
            }
        }
    }

    @POST
    @Path("/token")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    fun token(
        @FormParam("grant_type") grantType: String?,
        @FormParam("client_id") clientId: String?,
        @FormParam("code") code: String?,
        @FormParam("redirect_uri") redirectUri: String?,
        @FormParam("code_verifier") verifier: String?,
        @FormParam("refresh_token") refreshToken: String?,
        @FormParam("scope") scope: String?,
        @HeaderParam(HttpHeaders.AUTHORIZATION) authorization: String?,
    ): Response {
        return try {
            val result = when (grantType) {
                "authorization_code" -> exchangeAuthorizationCode.execute(
                    clientId.orEmpty(),
                    code.orEmpty(),
                    redirectUri.orEmpty(),
                    verifier.orEmpty(),
                )
                "refresh_token" -> refreshAccessToken.execute(clientId.orEmpty(), refreshToken.orEmpty(), scope)
                "client_credentials" -> {
                    val credentials = basicCredentials(authorization)
                    issueServiceToken.execute(credentials.first, credentials.second, scope)
                }
                null -> throw OAuthTokenException("invalid_request", "grant_type is required")
                else -> throw OAuthTokenException("unsupported_grant_type", "Unsupported grant_type")
            }
            Response.ok(
                TokenResponse(
                    accessToken = result.accessToken,
                    expiresIn = result.expiresIn,
                    refreshToken = result.refreshToken,
                    scope = result.scopes.asString(),
                ),
            ).header("Cache-Control", "no-store").header("Pragma", "no-cache").build()
        } catch (exception: OAuthTokenException) {
            val status = if (exception.authenticationRequired) {
                Response.Status.UNAUTHORIZED
            } else {
                Response.Status.BAD_REQUEST
            }
            val response = Response.status(status)
                .entity(OAuthErrorResponse(exception.error, exception.description))
                .type(MediaType.APPLICATION_JSON)
                .header("Cache-Control", "no-store")
                .header("Pragma", "no-cache")
            if (exception.authenticationRequired) {
                response.header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"monster-tamer\"")
            }
            response.build()
        }
    }

    private fun basicCredentials(authorization: String?): Pair<String?, String?> {
        if (authorization == null || !authorization.startsWith("Basic ", ignoreCase = true)) {
            return null to null
        }
        return try {
            val decoded = String(Base64.getDecoder().decode(authorization.substring(6)), Charsets.UTF_8)
            val separator = decoded.indexOf(':')
            if (separator < 0) {
                null to null
            } else {
                decoded.substring(0, separator) to decoded.substring(separator + 1)
            }
        } catch (_: IllegalArgumentException) {
            null to null
        }
    }
}
