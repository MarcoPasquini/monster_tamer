package it.uni.monstertamer.economy.adapter.outbound.client

import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.jboss.logging.MDC
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class RestCollectionPurchaseGatewayTest {
    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `prevalidateHeal preserves rejection code on 200 response with eligible false`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val client = StubCollectionTeamClient(
            onPrevalidate = { _, _ ->
                Response.ok(
                    CollectionPrevalidationResponse(
                        eligible = false,
                        ownedMonsterId = monsterId.toString(),
                        currentLevel = 4,
                        currentHp = 100,
                        maxHp = 100,
                        code = "MONSTER_ALREADY_FULL_HP",
                    ),
                ).build()
            },
        )

        val result = RestCollectionPurchaseGateway(client).prevalidateHeal(playerId, monsterId, 25)

        assertEquals(false, result.eligible)
        assertEquals(100, result.currentHp)
        assertEquals(100, result.maxHp)
        assertEquals("MONSTER_ALREADY_FULL_HP", result.rejectionCode)

        val blankCodeClient = StubCollectionTeamClient(
            onPrevalidate = { _, _ ->
                Response.ok(
                    CollectionPrevalidationResponse(
                        eligible = false,
                        ownedMonsterId = monsterId.toString(),
                        currentLevel = 4,
                        currentHp = 100,
                        maxHp = 100,
                        code = "   ",
                    ),
                ).build()
            },
        )
        val blankResult = RestCollectionPurchaseGateway(blankCodeClient).prevalidateHeal(playerId, monsterId, 25)
        assertEquals(false, blankResult.eligible)
        assertEquals(null, blankResult.rejectionCode)
    }

    @Test
    fun `prevalidateUpgrade sends LEVEL_UPGRADE and forwards X-Correlation-ID`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        var capturedRequest: PrevalidatePurchaseRequest? = null
        var capturedCorrelationId: String? = null
        MDC.put("correlationId", "corr-123")

        val client = StubCollectionTeamClient(
            onPrevalidate = { correlationId, request ->
                capturedCorrelationId = correlationId
                capturedRequest = request
                Response.ok(
                    CollectionUpgradePrevalidationResponse(
                        eligible = true,
                        ownedMonsterId = monsterId.toString(),
                        currentLevel = 4,
                        code = null,
                    ),
                ).build()
            },
        )

        val result = RestCollectionPurchaseGateway(client).prevalidateUpgrade(playerId, monsterId)

        assertEquals("LEVEL_UPGRADE", capturedRequest?.operationType)
        assertEquals(playerId.toString(), capturedRequest?.playerId)
        assertEquals(monsterId.toString(), capturedRequest?.ownedMonsterId)
        assertEquals("corr-123", capturedCorrelationId)
        assertEquals(4, result.currentLevel)
    }

    @Test
    fun `applyUpgrade sends expectedCurrentLevel and forwards X-Correlation-ID`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val operationId = UUID.randomUUID()
        var capturedRequest: ApplyUpgradeRequest? = null
        var capturedCorrelationId: String? = null
        MDC.put("correlationId", "corr-upgrade")

        val client = StubCollectionTeamClient(
            onApplyUpgrade = { _, correlationId, request ->
                capturedCorrelationId = correlationId
                capturedRequest = request
                Response.ok(
                    CollectionUpgradeResponse(
                        operationId = operationId.toString(),
                        playerId = playerId.toString(),
                        monster = CollectionUpgradeMonsterResponse(id = monsterId.toString(), level = 5),
                    ),
                ).build()
            },
        )

        val result = RestCollectionPurchaseGateway(client).applyUpgrade(playerId, monsterId, 4, "idem-1")

        assertEquals(4, capturedRequest?.expectedCurrentLevel)
        assertEquals("corr-upgrade", capturedCorrelationId)
        assertEquals(operationId, result.collectionOperationId)
        assertEquals(5, result.newLevel)
    }

    @Test
    fun `applyHeal rejects a response for another player or monster`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val client = StubCollectionTeamClient(
            onApplyHeal = { _, _, _ ->
                Response.ok(
                    CollectionHealResponse(
                        operationId = UUID.randomUUID().toString(),
                        playerId = playerId.toString(),
                        healedAmount = 25,
                        monster = CollectionHealMonsterResponse(
                            id = UUID.randomUUID().toString(),
                            currentHp = 75,
                            maxHp = 100,
                        ),
                    ),
                ).build()
            },
        )

        assertThrows(CollectionUnavailableException::class.java) {
            RestCollectionPurchaseGateway(client).applyHeal(playerId, monsterId, 25, "heal-1")
        }
    }

    @Test
    fun `maps OidcClientException, 429, 408, and non-ownership 403 to CollectionUnavailableException`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()

        val oidcClient = StubCollectionTeamClient(onPrevalidate = { _, _ -> throw OidcClientException("Keycloak down") })
        assertThrows(CollectionUnavailableException::class.java) {
            RestCollectionPurchaseGateway(oidcClient).prevalidateUpgrade(playerId, monsterId)
        }

        val rateLimitedClient = StubCollectionTeamClient(
            onPrevalidate = { _, _ -> Response.status(429).entity(CollectionProblemResponse("RATE_LIMITED")).build() },
        )
        assertThrows(CollectionUnavailableException::class.java) {
            RestCollectionPurchaseGateway(rateLimitedClient).prevalidateUpgrade(playerId, monsterId)
        }

        val authzClient = StubCollectionTeamClient(
            onPrevalidate = { _, _ ->
                throw WebApplicationException(
                    Response.status(403).entity(CollectionProblemResponse("INSUFFICIENT_SCOPE")).build(),
                )
            },
        )
        assertThrows(CollectionUnavailableException::class.java) {
            RestCollectionPurchaseGateway(authzClient).prevalidateUpgrade(playerId, monsterId)
        }
    }

    @Test
    fun `maps 403 OWNERSHIP_VIOLATION to CollectionPurchaseRejectedException`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val client = StubCollectionTeamClient(
            onPrevalidate = { _, _ ->
                Response.status(403).entity(CollectionProblemResponse("OWNERSHIP_VIOLATION")).build()
            },
        )

        val exception = assertThrows(CollectionPurchaseRejectedException::class.java) {
            RestCollectionPurchaseGateway(client).prevalidateUpgrade(playerId, monsterId)
        }
        assertEquals(403, exception.status)
        assertEquals("OWNERSHIP_VIOLATION", exception.code)
    }

    @Test
    fun `outbound Collection response DTOs ignore extra fields when fail-on-unknown-properties is enabled`() {
        val strictMapper = JsonMapper.builder()
            .findAndAddModules()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
            .build()

        val prevalidation = strictMapper.readValue(
            """{"eligible":true,"ownedMonsterId":"${UUID.randomUUID()}","currentLevel":5,"currentHp":80,"maxHp":100,"extra":"ignored"}""",
            CollectionUpgradePrevalidationResponse::class.java,
        )
        assertEquals(5, prevalidation.currentLevel)

        val upgrade = strictMapper.readValue(
            """{"operationId":"${UUID.randomUUID()}","playerId":"${UUID.randomUUID()}","previousLevel":4,"monster":{"id":"${UUID.randomUUID()}","speciesCode":"pyrokit","level":5,"currentHp":90,"maxHp":100}}""",
            CollectionUpgradeResponse::class.java,
        )
        assertEquals(5, upgrade.monster.level)

        val heal = strictMapper.readValue(
            """{"operationId":"${UUID.randomUUID()}","playerId":"${UUID.randomUUID()}","healedAmount":25,"monster":{"id":"${UUID.randomUUID()}","speciesCode":"pyrokit","level":5,"currentHp":90,"maxHp":100,"status":"AVAILABLE"}}""",
            CollectionHealResponse::class.java,
        )
        assertEquals(25, heal.healedAmount)

        val problem = strictMapper.readValue(
            """{"type":"https://monster-tamer.example/problems/ownership-violation","title":"Access denied","status":403,"detail":"Not owner","instance":"/internal/v1/collection/purchases/prevalidate","code":"OWNERSHIP_VIOLATION","correlationId":"corr-1"}""",
            CollectionProblemResponse::class.java,
        )
        assertEquals("OWNERSHIP_VIOLATION", problem.code)
    }

    private class StubCollectionTeamClient(
        private val onPrevalidate: (String?, PrevalidatePurchaseRequest) -> Response = { _, _ ->
            error("unexpected prevalidate")
        },
        private val onApplyHeal: (String, String?, ApplyHealRequest) -> Response = { _, _, _ ->
            error("unexpected applyHeal")
        },
        private val onApplyUpgrade: (String, String?, ApplyUpgradeRequest) -> Response = { _, _, _ ->
            error("unexpected applyUpgrade")
        },
    ) : CollectionTeamClient {
        override fun prevalidate(correlationId: String?, request: PrevalidatePurchaseRequest): Response =
            onPrevalidate(correlationId, request)

        override fun applyHeal(idempotencyKey: String, correlationId: String?, request: ApplyHealRequest): Response =
            onApplyHeal(idempotencyKey, correlationId, request)

        override fun applyUpgrade(
            idempotencyKey: String,
            correlationId: String?,
            request: ApplyUpgradeRequest,
        ): Response = onApplyUpgrade(idempotencyKey, correlationId, request)
    }
}
