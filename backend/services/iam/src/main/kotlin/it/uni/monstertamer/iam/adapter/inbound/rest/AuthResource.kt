package it.uni.monstertamer.iam.adapter.inbound.rest

import it.uni.monstertamer.iam.adapter.inbound.rest.dto.AccountResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.LoginRequest
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.LogoutRequest
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.RegisterAccountRequest
import it.uni.monstertamer.iam.application.usecase.AuthenticateAccountUseCase
import it.uni.monstertamer.iam.application.usecase.LogoutAccountUseCase
import it.uni.monstertamer.iam.application.usecase.RegisterAccountUseCase
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.CookieParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.NewCookie
import jakarta.ws.rs.core.Response
import java.util.Date

@Path("/api/v1/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
class AuthResource(
    private val registerAccount: RegisterAccountUseCase,
    private val authenticateAccount: AuthenticateAccountUseCase,
    private val logoutAccount: LogoutAccountUseCase,
) {
    @POST
    @Path("/register")
    fun register(@Valid request: RegisterAccountRequest): Response {
        val result = registerAccount.execute(request.username.orEmpty(), request.password.orEmpty())
        return Response.status(Response.Status.CREATED)
            .entity(AccountResponse(result.id.toString(), result.username))
            .header("Cache-Control", "no-store")
            .build()
    }

    @POST
    @Path("/login")
    fun login(@Valid request: LoginRequest): Response {
        val result = authenticateAccount.execute(request.username.orEmpty(), request.password.orEmpty())
        val sessionCookie = NewCookie.Builder(SESSION_COOKIE)
            .value(result.sessionToken)
            .path("/")
            .httpOnly(true)
            .secure(true)
            .sameSite(NewCookie.SameSite.LAX)
            .maxAge(result.maxAgeSeconds.toInt())
            .expiry(Date.from(result.expiresAt))
            .build()
        return Response.noContent()
            .cookie(sessionCookie)
            .header("Cache-Control", "no-store")
            .build()
    }

    @POST
    @Path("/logout")
    fun logout(
        @CookieParam(SESSION_COOKIE) sessionToken: String?,
        request: LogoutRequest,
    ): Response {
        logoutAccount.execute(sessionToken, request.refreshToken)
        val expiredCookie = NewCookie.Builder(SESSION_COOKIE)
            .value("")
            .path("/")
            .httpOnly(true)
            .secure(true)
            .sameSite(NewCookie.SameSite.LAX)
            .maxAge(0)
            .expiry(Date(0))
            .build()
        return Response.noContent()
            .cookie(expiredCookie)
            .header("Cache-Control", "no-store")
            .build()
    }

    companion object {
        const val SESSION_COOKIE = "__Host-iam_session"
    }
}
