package it.uni.monstertamer.encounter.adapter.outbound.client

import tools.jackson.databind.json.JsonMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.encounter.StubUpstreamServicesResource
import it.uni.monstertamer.encounter.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.exception.TeamServiceUnavailableException
import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import jakarta.enterprise.inject.Vetoed
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.core.Response
import org.jboss.logging.MDC
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class RestTeamGatewayTest {
    private val objectMapper = JsonMapper.builder().findAndAddModules().build()

    @AfterEach
    fun clearMdc() {
        MDC.clear()
    }

    @Test
    fun `validateTeam sends playerId and X-Correlation-ID to internal endpoint and returns validated snapshot`() {
        val playerId = UUID.randomUUID()
        var capturedCorrelationId: String? = null
        var capturedRequest: ValidateTeamClientRequest? = null
        MDC.put("correlationId", "corr-team-val-01")

        val client = StubTeamRestClient { correlationId, request ->
            capturedCorrelationId = correlationId
            capturedRequest = request
            Response.ok(StubUpstreamServicesResource.defaultValidTeamJson(playerId.toString())).build()
        }

        val snapshot = RestTeamGateway(client, objectMapper).fetchAndValidateActiveTeam(playerId)

        assertEquals("corr-team-val-01", capturedCorrelationId)
        assertEquals(playerId.toString(), capturedRequest?.playerId)
        assertEquals(playerId, snapshot.playerId)
        assertEquals(2, snapshot.members.size)
        assertEquals(1, client.calls)
    }

    @Test
    fun `maps 422 Problem Details to DomainRuleException without retrying`() {
        val playerId = UUID.randomUUID()
        val client = StubTeamRestClient { _, _ ->
            Response.status(422)
                .entity(
                    """{"code":"TEAM_MONSTER_INELIGIBLE","title":"Active team is not valid for an encounter","detail":"Remove or heal exhausted monsters"}""",
                )
                .build()
        }

        val exception = assertThrows(DomainRuleException::class.java) {
            RestTeamGateway(client, objectMapper).fetchAndValidateActiveTeam(playerId)
        }

        assertEquals("TEAM_MONSTER_INELIGIBLE", exception.code)
        assertEquals("Remove or heal exhausted monsters", exception.message)
        assertEquals(1, client.calls)
    }

    @Test
    fun `retries transient 503 and transport errors once and maps OidcClientException or 403 to unavailable`() {
        val playerId = UUID.randomUUID()
        var attempts = 0
        val transientClient = StubTeamRestClient { _, _ ->
            attempts++
            if (attempts == 1) {
                Response.status(503).entity("""{"code":"CATALOG_UNAVAILABLE"}""").build()
            } else {
                Response.ok(StubUpstreamServicesResource.defaultValidTeamJson(playerId.toString())).build()
            }
        }
        val recovered = RestTeamGateway(transientClient, objectMapper).fetchAndValidateActiveTeam(playerId)
        assertEquals(2, recovered.members.size)
        assertEquals(2, transientClient.calls)

        val oidcFailClient = StubTeamRestClient { _, _ -> throw OidcClientException("Keycloak down") }
        assertThrows(TeamServiceUnavailableException::class.java) {
            RestTeamGateway(oidcFailClient, objectMapper).fetchAndValidateActiveTeam(playerId)
        }
        assertEquals(1, oidcFailClient.calls)

        val forbiddenClient = StubTeamRestClient { _, _ -> Response.status(403).entity("""{"code":"FORBIDDEN"}""").build() }
        assertThrows(TeamServiceUnavailableException::class.java) {
            RestTeamGateway(forbiddenClient, objectMapper).fetchAndValidateActiveTeam(playerId)
        }
        assertEquals(1, forbiddenClient.calls)

        val timeoutClient = StubTeamRestClient { _, _ -> throw ProcessingException("timeout") }
        assertThrows(TeamServiceUnavailableException::class.java) {
            RestTeamGateway(timeoutClient, objectMapper).fetchAndValidateActiveTeam(playerId)
        }
        assertEquals(2, timeoutClient.calls)
    }

    @Test
    fun `rejects team snapshot belonging to another player with OwnershipViolationException`() {
        val playerId = UUID.randomUUID()
        val otherPlayerId = UUID.randomUUID()
        val client = StubTeamRestClient { _, _ ->
            Response.ok(StubUpstreamServicesResource.defaultValidTeamJson(otherPlayerId.toString())).build()
        }

        assertThrows(OwnershipViolationException::class.java) {
            RestTeamGateway(client, objectMapper).fetchAndValidateActiveTeam(playerId)
        }
    }

    @Test
    fun `forwards lastCompletedEncounterId and maps 409 ENCOUNTER_SETTLEMENT_PENDING without retrying`() {
        val playerId = UUID.randomUUID()
        val completedEncounterId = UUID.randomUUID()
        var capturedRequest: ValidateTeamClientRequest? = null
        val client = StubTeamRestClient { _, request ->
            capturedRequest = request
            Response.status(409)
                .entity(
                    """{"code":"ENCOUNTER_SETTLEMENT_PENDING","title":"Previous encounter settlement is still in progress","detail":"Settlement pending"}""",
                )
                .build()
        }

        val exception = assertThrows(EncounterSettlementPendingException::class.java) {
            RestTeamGateway(client, objectMapper).fetchAndValidateActiveTeam(playerId, completedEncounterId)
        }

        assertEquals(completedEncounterId.toString(), capturedRequest?.lastCompletedEncounterId)
        assertEquals(completedEncounterId, exception.encounterId)
        assertEquals(1, client.calls)
    }

    @Vetoed
    private class StubTeamRestClient(
        private val handler: (String?, ValidateTeamClientRequest) -> Response,
    ) : TeamRestClient {
        var calls = 0

        override fun validateTeam(correlationId: String?, request: ValidateTeamClientRequest): Response {
            calls++
            return handler(correlationId, request)
        }
    }
}
