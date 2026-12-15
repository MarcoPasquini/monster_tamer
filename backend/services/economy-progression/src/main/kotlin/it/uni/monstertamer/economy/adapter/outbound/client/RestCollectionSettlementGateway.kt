package it.uni.monstertamer.economy.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.economy.application.exception.CollectionSettlementRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionSettlementUnavailableException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionSettlementGateway
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestCollectionSettlementGateway(
    @RestClient private val client: CollectionSettlementClient,
    private val objectMapper: ObjectMapper,
) : CollectionSettlementGateway {
    override fun applyConsequences(command: EncounterCompletedCommand): CollectionConsequenceResult {
        val response = try {
            client.applyConsequences(
                idempotencyKey = "encounter-settlement:${command.encounterId}:consequences",
                correlationId = command.correlationId,
                request = ApplyEncounterConsequencesRequest(
                    playerId = command.playerId.toString(),
                    encounterId = command.encounterId.toString(),
                    outcome = command.outcome.name,
                    teamMonsters = command.teamMonsters.map {
                        BattleMonsterOutcomeRequest(it.ownedMonsterId.toString(), it.remainingHp)
                    },
                    knockedOutOrder = command.knockedOutOrder.map { it.toString() },
                    flightPenaltyMonsterId = command.flightPenaltyMonsterId?.toString(),
                    defeatedOpponent = command.defeatedOpponent?.let {
                        DefeatedOpponentRequest(it.speciesId.toString(), it.level)
                    },
                ),
            )
        } catch (exception: WebApplicationException) {
            exception.response ?: throw CollectionSettlementUnavailableException(exception)
        } catch (exception: OidcClientException) {
            throw CollectionSettlementUnavailableException(exception)
        } catch (exception: ProcessingException) {
            throw CollectionSettlementUnavailableException(exception)
        }

        try {
            if (response.status != Response.Status.OK.statusCode) {
                val code = errorCode(response)
                if (response.status in RETRYABLE_STATUSES ||
                    response.status == HTTP_UNAUTHORIZED ||
                    (response.status == HTTP_FORBIDDEN && code !in OWNERSHIP_REJECTION_CODES)
                ) {
                    throw CollectionSettlementUnavailableException()
                }
                if (response.status in 400..499) {
                    throw CollectionSettlementRejectedException(code)
                }
                throw CollectionSettlementUnavailableException()
            }
            val raw = response.readEntity(String::class.java)
            val body = objectMapper.readTree(raw)
            if (body.get("encounterId")?.asText() != command.encounterId.toString() ||
                body.get("playerId")?.asText() != command.playerId.toString() ||
                body.get("outcome")?.asText() != command.outcome.name
            ) {
                throw CollectionSettlementUnavailableException()
            }
            return CollectionConsequenceResult(
                operationId = UUID.fromString(body.get("operationId").asText()),
                acquisitionOutcome = AcquisitionOutcome.valueOf(body.get("acquisitionOutcome").asText()),
                rawPayloadJson = raw,
            )
        } catch (exception: CollectionSettlementRejectedException) {
            throw exception
        } catch (exception: CollectionSettlementUnavailableException) {
            throw exception
        } catch (exception: RuntimeException) {
            throw CollectionSettlementUnavailableException(exception)
        } finally {
            response.close()
        }
    }

    private fun errorCode(response: Response): String = try {
        val raw = response.readEntity(String::class.java)
        objectMapper.readTree(raw).get("code")?.asText() ?: "COLLECTION_REJECTED"
    } catch (_: RuntimeException) {
        "COLLECTION_REJECTED"
    }

    companion object {
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private val RETRYABLE_STATUSES = setOf(408, 429)
        private val OWNERSHIP_REJECTION_CODES = setOf("OWNERSHIP_VIOLATION", "MONSTER_NOT_FOUND")
    }
}
