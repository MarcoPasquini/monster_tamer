package it.uni.monstertamer.profile.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamScopeInsufficientException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class RestGatewaysTest {
    private val objectMapper = ObjectMapper()
    private val playerId = UUID.randomUUID()
    private val opId = UUID.randomUUID()
    private val speciesId = UUID.fromString("51111111-1111-4111-8111-000000000001")

    @Test
    fun `collection starter gateway retries once on transient 503 and fails fast on 422 or OIDC error`() {
        var calls = 0
        val starterOpId = UUID.randomUUID()
        val ownedId = UUID.randomUUID()
        val successBody = """{"operationId":"$starterOpId","playerId":"$playerId","monsters":[{"id":"$ownedId","speciesId":"$speciesId","speciesCode":"pyrokit","speciesName":"Pyrokit","elementType":"FIRE","level":1,"currentHp":95,"maxHp":95}]}"""

        val transientThenSuccessClient = object : CollectionStarterRestClient {
            override fun grantStarters(
                idempotencyKey: String,
                correlationId: String?,
                request: GrantStartersClientRequest,
            ): Response {
                calls++
                return if (calls == 1) {
                    Response.status(503).type(MediaType.APPLICATION_JSON).entity("""{"code":"CATALOG_UNAVAILABLE"}""").build()
                } else {
                    Response.status(201).type(MediaType.APPLICATION_JSON).entity(successBody).build()
                }
            }
        }
        val gateway = RestCollectionStarterGateway(transientThenSuccessClient, objectMapper)
        val receipt = gateway.grantStarters(opId, playerId, listOf(speciesId))
        assertEquals(2, calls)
        assertEquals(starterOpId, receipt.operationId)
        assertEquals(ownedId, receipt.starters.single().ownedMonsterId)

        // Permanent 422 does not retry
        var permCalls = 0
        val permanentClient = object : CollectionStarterRestClient {
            override fun grantStarters(
                idempotencyKey: String,
                correlationId: String?,
                request: GrantStartersClientRequest,
            ): Response {
                permCalls++
                return Response.status(422).type(MediaType.APPLICATION_JSON)
                    .entity("""{"code":"UNKNOWN_SPECIES","detail":"Unknown species"}""").build()
            }
        }
        val permEx = assertThrows(UpstreamPermanentRejectionException::class.java) {
            RestCollectionStarterGateway(permanentClient, objectMapper).grantStarters(opId, playerId, listOf(speciesId))
        }
        assertEquals(1, permCalls)
        assertEquals(422, permEx.statusCode)
        assertEquals("UNKNOWN_SPECIES", permEx.code)

        // OIDC failure fails fast without retry
        var oidcCalls = 0
        val oidcFailClient = object : CollectionStarterRestClient {
            override fun grantStarters(
                idempotencyKey: String,
                correlationId: String?,
                request: GrantStartersClientRequest,
            ): Response {
                oidcCalls++
                throw OidcClientException("Token endpoint unreachable")
            }
        }
        val oidcEx = assertThrows(UpstreamServiceUnavailableException::class.java) {
            RestCollectionStarterGateway(oidcFailClient, objectMapper).grantStarters(opId, playerId, listOf(speciesId))
        }
        assertEquals(1, oidcCalls)
        assertEquals("COLLECTION_UNAVAILABLE", oidcEx.code)
    }

    @Test
    fun `economy wallet gateway retries once on transport error maps 403 scope and rejects malformed payload`() {
        var calls = 0
        val retryClient = object : EconomyWalletRestClient {
            override fun getWallet(correlationId: String?): Response {
                calls++
                if (calls == 1) {
                    throw ProcessingException("read timed out")
                }
                return Response.ok("""{"balanceCoins":250}""", MediaType.APPLICATION_JSON).build()
            }
        }
        val receipt = RestEconomyWalletGateway(retryClient, objectMapper).verifyWallet(playerId)
        assertEquals(2, calls)
        assertEquals(250L, receipt.balanceCoins)

        // 403 INSUFFICIENT_SCOPE fails fast with UpstreamScopeInsufficientException
        var scopeCalls = 0
        val scopeClient = object : EconomyWalletRestClient {
            override fun getWallet(correlationId: String?): Response {
                scopeCalls++
                return Response.status(403).type(MediaType.APPLICATION_JSON)
                    .entity("""{"code":"INSUFFICIENT_SCOPE"}""").build()
            }
        }
        val scopeEx = assertThrows(UpstreamScopeInsufficientException::class.java) {
            RestEconomyWalletGateway(scopeClient, objectMapper).verifyWallet(playerId)
        }
        assertEquals(1, scopeCalls)
        assertEquals("game:read", scopeEx.requiredScope)

        // Negative balance rejected as ECONOMY_UNAVAILABLE
        val badBalanceClient = object : EconomyWalletRestClient {
            override fun getWallet(correlationId: String?): Response =
                Response.ok("""{"balanceCoins":-5}""", MediaType.APPLICATION_JSON).build()
        }
        val badEx = assertThrows(UpstreamServiceUnavailableException::class.java) {
            RestEconomyWalletGateway(badBalanceClient, objectMapper).verifyWallet(playerId)
        }
        assertEquals("ECONOMY_UNAVAILABLE", badEx.code)
    }
}
