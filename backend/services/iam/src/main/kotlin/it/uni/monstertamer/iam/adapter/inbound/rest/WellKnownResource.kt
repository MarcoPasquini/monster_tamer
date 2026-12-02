package it.uni.monstertamer.iam.adapter.inbound.rest

import it.uni.monstertamer.iam.adapter.inbound.rest.dto.AuthorizationServerMetadataResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.JsonWebKeyResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.JsonWebKeySetResponse
import it.uni.monstertamer.iam.application.usecase.GetAuthorizationServerMetadataUseCase
import it.uni.monstertamer.iam.application.usecase.GetVerificationKeysUseCase
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType

@Path("/.well-known")
@Produces(MediaType.APPLICATION_JSON)
class WellKnownResource(
    private val getVerificationKeys: GetVerificationKeysUseCase,
    private val getMetadata: GetAuthorizationServerMetadataUseCase,
) {
    @GET
    @Path("/jwks.json")
    fun jwks(): JsonWebKeySetResponse {
        val key = getVerificationKeys.execute()
        return JsonWebKeySetResponse(
            listOf(JsonWebKeyResponse(kid = key.keyId, n = key.modulus, e = key.exponent)),
        )
    }

    @GET
    @Path("/oauth-authorization-server")
    fun metadata(): AuthorizationServerMetadataResponse {
        val metadata = getMetadata.execute()
        return AuthorizationServerMetadataResponse(
            issuer = metadata.issuer,
            authorizationEndpoint = metadata.authorizationEndpoint,
            tokenEndpoint = metadata.tokenEndpoint,
            jwksUri = metadata.jwksUri,
            scopesSupported = metadata.scopes,
        )
    }
}
