package it.uni.monstertamer.profile.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
    fun `economy wallet gateway sends idempotent init command retries transport errors and handles conflicts`() {
        var calls = 0
        val walletOpId = UUID.randomUUID()
        val retryClient = object : EconomyWalletRestClient {
            override fun initializeWallet(
                idempotencyKey: String,
                correlationId: String?,
                request: InitializeWalletClientRequest,
            ): Response {
                assertEquals(opId.toString(), idempotencyKey)
                assertEquals(playerId.toString(), request.playerId)
                calls++
                if (calls == 1) {
                    throw ProcessingException("read timed out")
                }
                return Response.status(201)
                    .type(MediaType.APPLICATION_JSON)
                    .entity("""{"operationId":"$walletOpId","playerId":"$playerId","balanceCoins":0}""")
                    .build()
            }
        }
        val receipt = RestEconomyWalletGateway(retryClient, objectMapper).initializeWallet(opId, playerId)
        assertEquals(2, calls)
        assertEquals(walletOpId, receipt.operationId)
        assertEquals(0L, receipt.balanceCoins)

        // 409 IDEMPOTENCY_KEY_REUSED fails fast without retrying
        var conflictCalls = 0
        val conflictClient = object : EconomyWalletRestClient {
            override fun initializeWallet(
                idempotencyKey: String,
                correlationId: String?,
                request: InitializeWalletClientRequest,
            ): Response {
                conflictCalls++
                return Response.status(409).type(MediaType.APPLICATION_JSON)
                    .entity("""{"code":"IDEMPOTENCY_KEY_REUSED","detail":"Key reused"}""").build()
            }
        }
        val conflictEx = assertThrows(UpstreamPermanentRejectionException::class.java) {
            RestEconomyWalletGateway(conflictClient, objectMapper).initializeWallet(opId, playerId)
        }
        assertEquals(1, conflictCalls)
        assertEquals("IDEMPOTENCY_KEY_REUSED", conflictEx.code)

        // Negative balance rejected as ECONOMY_UNAVAILABLE
        val badBalanceClient = object : EconomyWalletRestClient {
            override fun initializeWallet(
                idempotencyKey: String,
                correlationId: String?,
                request: InitializeWalletClientRequest,
            ): Response = Response.status(201)
                .type(MediaType.APPLICATION_JSON)
                .entity("""{"operationId":"$walletOpId","playerId":"$playerId","balanceCoins":-5}""")
                .build()
        }
        val badEx = assertThrows(UpstreamServiceUnavailableException::class.java) {
            RestEconomyWalletGateway(badBalanceClient, objectMapper).initializeWallet(opId, playerId)
        }
        assertEquals("ECONOMY_UNAVAILABLE", badEx.code)
    }

    @Test
    fun `iam account gateway searches parses totalCount maps 404 to null and retries transient failures`() {
        val targetId = UUID.randomUUID()
        val callerId = UUID.randomUUID()
        var searchCalls = 0
        val client = object : IamAccountRestClient {
            override fun searchAccounts(
                query: String,
                excludeAccountId: String,
                limit: Int,
                correlationId: String?,
            ): Response {
                searchCalls++
                return if (searchCalls == 1) {
                    Response.status(503).type(MediaType.APPLICATION_JSON).entity("""{"code":"INTERNAL_ERROR"}""").build()
                } else {
                    Response.ok(
                        """{"accounts":[{"id":"$targetId","username":"ash_ketchum"}],"totalCount":7}""",
                        MediaType.APPLICATION_JSON,
                    ).build()
                }
            }

            override fun getAccount(accountId: String, correlationId: String?): Response =
                if (accountId == targetId.toString()) {
                    Response.ok("""{"id":"$targetId","username":"ash_ketchum"}""", MediaType.APPLICATION_JSON).build()
                } else {
                    Response.status(404).type(MediaType.APPLICATION_JSON)
                        .entity("""{"code":"ACCOUNT_NOT_FOUND"}""").build()
                }

            override fun lookupAccounts(
                correlationId: String?,
                request: BatchAccountLookupClientRequest,
            ): Response = Response.ok(
                """{"accounts":[{"id":"$targetId","username":"ash_ketchum"}]}""",
                MediaType.APPLICATION_JSON,
            ).build()
        }

        val gateway = RestIamAccountGateway(client, objectMapper)
        val search = gateway.searchAccountsByUsername("ash", callerId, 1)
        assertEquals(2, searchCalls)
        assertEquals(7L, search.totalCount)
        assertEquals("ash_ketchum", search.accounts.single().username)

        assertEquals("ash_ketchum", gateway.findAccountById(targetId)?.username)
        assertNull(gateway.findAccountById(UUID.randomUUID()))
        assertEquals("ash_ketchum", gateway.findAccountsByIds(setOf(targetId))[targetId]?.username)
    }
}
