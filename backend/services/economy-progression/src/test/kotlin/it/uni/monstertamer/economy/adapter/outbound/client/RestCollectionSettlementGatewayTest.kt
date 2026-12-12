package it.uni.monstertamer.economy.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.economy.SettlementTestFixtures
import it.uni.monstertamer.economy.application.exception.CollectionSettlementRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionSettlementUnavailableException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import jakarta.ws.rs.core.Response
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class RestCollectionSettlementGatewayTest {
    private val objectMapper = ObjectMapper()

    @Test
    fun `applies consequences with the natural encounter idempotency key and validates the result`() {
        val command = SettlementTestFixtures.command()
        val operationId = UUID.randomUUID()
        var capturedKey: String? = null
        var capturedRequest: ApplyEncounterConsequencesRequest? = null
        val client = StubCollectionSettlementClient { key, _, request ->
            capturedKey = key
            capturedRequest = request
            Response.ok(
                """{"operationId":"$operationId","encounterId":"${command.encounterId}","playerId":"${command.playerId}","outcome":"VICTORY","acquisitionOutcome":"DUPLICATE_BONUS_ELIGIBLE"}""",
            ).build()
        }

        val result = RestCollectionSettlementGateway(client, objectMapper).applyConsequences(command)

        assertEquals("encounter-settlement:${command.encounterId}:consequences", capturedKey)
        assertEquals(command.encounterId.toString(), capturedRequest?.encounterId)
        assertEquals(command.teamMonsters.size, capturedRequest?.teamMonsters?.size)
        assertEquals(operationId, result.operationId)
        assertEquals(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE, result.acquisitionOutcome)
    }

    @Test
    fun `rejects definitive collection failures without treating them as unknown outcomes`() {
        val command = SettlementTestFixtures.command()
        val client = StubCollectionSettlementClient { _, _, _ ->
            Response.status(409).entity("""{"code":"IDEMPOTENCY_KEY_REUSED"}""").build()
        }

        val exception = assertThrows(CollectionSettlementRejectedException::class.java) {
            RestCollectionSettlementGateway(client, objectMapper).applyConsequences(command)
        }
        assertEquals("IDEMPOTENCY_KEY_REUSED", exception.code)
    }

    @Test
    fun `treats an inconsistent success response as an unknown outcome`() {
        val command = SettlementTestFixtures.command()
        val client = StubCollectionSettlementClient { _, _, _ ->
            Response.ok(
                """{"operationId":"${UUID.randomUUID()}","encounterId":"${command.encounterId}","playerId":"${UUID.randomUUID()}","outcome":"VICTORY","acquisitionOutcome":"ACQUIRED"}""",
            ).build()
        }

        assertThrows(CollectionSettlementUnavailableException::class.java) {
            RestCollectionSettlementGateway(client, objectMapper).applyConsequences(command)
        }
    }

    private fun interface StubCollectionSettlementClient : CollectionSettlementClient {
        override fun applyConsequences(
            idempotencyKey: String,
            correlationId: String,
            request: ApplyEncounterConsequencesRequest,
        ): Response
    }
}
