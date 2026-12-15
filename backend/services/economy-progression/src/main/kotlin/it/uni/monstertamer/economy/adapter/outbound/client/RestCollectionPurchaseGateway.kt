package it.uni.monstertamer.economy.adapter.outbound.client

import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealPrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionPurchaseGateway
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradePrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestCollectionPurchaseGateway(
    @RestClient private val client: CollectionTeamClient,
) : CollectionPurchaseGateway, CollectionUpgradeGateway {
    override fun prevalidateHeal(
        playerId: UUID,
        ownedMonsterId: UUID,
        healAmountHp: Int,
    ): CollectionHealPrevalidation {
        val response = invoke {
            client.prevalidate(
                correlationId = currentCorrelationId(),
                request = PrevalidatePurchaseRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    operationType = HEAL_OPERATION_TYPE,
                    healAmount = healAmountHp,
                ),
            )
        }
        return response.readContractBody<CollectionPrevalidationResponse>().let {
            CollectionHealPrevalidation(
                eligible = it.eligible,
                currentHp = it.currentHp,
                maxHp = it.maxHp,
                rejectionCode = it.code?.takeIf(String::isNotBlank),
            )
        }
    }

    override fun applyHeal(
        playerId: UUID,
        ownedMonsterId: UUID,
        healAmountHp: Int,
        idempotencyKey: String,
    ): CollectionHealResult {
        val response = invoke {
            client.applyHeal(
                idempotencyKey = idempotencyKey,
                correlationId = currentCorrelationId(),
                request = ApplyHealRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    healAmount = healAmountHp,
                ),
            )
        }
        val result = response.readContractBody<CollectionHealResponse>()
        return try {
            if (result.playerId != playerId.toString() || result.monster.id != ownedMonsterId.toString()) {
                throw IllegalArgumentException("Collection returned an unexpected owner or monster")
            }
            CollectionHealResult(
                collectionOperationId = UUID.fromString(result.operationId),
                healedAmountHp = result.healedAmount,
                currentHp = result.monster.currentHp,
                maxHp = result.monster.maxHp,
            )
        } catch (exception: IllegalArgumentException) {
            throw CollectionUnavailableException(exception)
        }
    }

    override fun prevalidateUpgrade(
        playerId: UUID,
        ownedMonsterId: UUID,
    ): CollectionUpgradePrevalidation {
        val response = invoke {
            client.prevalidate(
                correlationId = currentCorrelationId(),
                request = PrevalidatePurchaseRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    operationType = UPGRADE_OPERATION_TYPE,
                    healAmount = null,
                ),
            )
        }
        val result = response.readContractBody<CollectionUpgradePrevalidationResponse>()
        if (result.ownedMonsterId != ownedMonsterId.toString() || result.currentLevel < 1) {
            throw CollectionUnavailableException()
        }
        return CollectionUpgradePrevalidation(
            eligible = result.eligible,
            currentLevel = result.currentLevel,
            rejectionCode = result.code?.takeIf(String::isNotBlank),
        )
    }

    override fun applyUpgrade(
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedLevel: Int,
        idempotencyKey: String,
    ): CollectionUpgradeResult {
        val response = invoke {
            client.applyUpgrade(
                idempotencyKey = idempotencyKey,
                correlationId = currentCorrelationId(),
                request = ApplyUpgradeRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    expectedCurrentLevel = expectedLevel,
                ),
            )
        }
        val result = response.readContractBody<CollectionUpgradeResponse>()
        return try {
            if (result.playerId != playerId.toString() || result.monster.id != ownedMonsterId.toString()) {
                throw IllegalArgumentException("Collection returned an unexpected owner or monster")
            }
            CollectionUpgradeResult(
                collectionOperationId = UUID.fromString(result.operationId),
                newLevel = result.monster.level,
            )
        } catch (exception: IllegalArgumentException) {
            throw CollectionUnavailableException(exception)
        }
    }

    private fun invoke(call: () -> Response): Response = try {
        call()
    } catch (exception: WebApplicationException) {
        exception.response ?: throw CollectionUnavailableException(exception)
    } catch (exception: OidcClientException) {
        throw CollectionUnavailableException(exception)
    } catch (exception: ProcessingException) {
        throw CollectionUnavailableException(exception)
    }

    private inline fun <reified T : Any> Response.readContractBody(): T {
        try {
            if (status != Response.Status.OK.statusCode) {
                if (status == HTTP_REQUEST_TIMEOUT || status == HTTP_TOO_MANY_REQUESTS) {
                    throw CollectionUnavailableException()
                }
                if (status in 400..499) {
                    val code = try {
                        readEntity(CollectionProblemResponse::class.java).code
                    } catch (_: ProcessingException) {
                        null
                    } ?: "COLLECTION_REJECTED"
                    if (status == HTTP_UNAUTHORIZED ||
                        (status == HTTP_FORBIDDEN && code !in OWNERSHIP_REJECTION_CODES)
                    ) {
                        throw CollectionUnavailableException()
                    }
                    throw CollectionPurchaseRejectedException(status, code)
                }
                throw CollectionUnavailableException()
            }
            return readEntity(T::class.java)
        } catch (exception: ProcessingException) {
            throw CollectionUnavailableException(exception)
        } finally {
            close()
        }
    }

    private fun currentCorrelationId(): String? = MDC.get("correlationId")?.toString()

    companion object {
        private const val HEAL_OPERATION_TYPE = "HEAL"
        private const val UPGRADE_OPERATION_TYPE = "LEVEL_UPGRADE"
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_REQUEST_TIMEOUT = 408
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val OWNERSHIP_REJECTION_CODES = setOf("OWNERSHIP_VIOLATION", "MONSTER_NOT_FOUND")
    }
}
