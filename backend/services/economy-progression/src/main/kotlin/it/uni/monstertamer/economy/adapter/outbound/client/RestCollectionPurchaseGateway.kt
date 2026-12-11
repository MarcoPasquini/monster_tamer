package it.uni.monstertamer.economy.adapter.outbound.client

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
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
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
                PrevalidatePurchaseRequest(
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
                request = ApplyHealRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    healAmount = healAmountHp,
                ),
            )
        }
        val result = response.readContractBody<CollectionHealResponse>()
        return try {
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
                PrevalidatePurchaseRequest(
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
            rejectionCode = result.code,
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
                request = ApplyUpgradeRequest(
                    playerId = playerId.toString(),
                    ownedMonsterId = ownedMonsterId.toString(),
                    expectedLevel = expectedLevel,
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
    } catch (exception: ProcessingException) {
        throw CollectionUnavailableException(exception)
    }

    private inline fun <reified T : Any> Response.readContractBody(): T {
        try {
            if (status != Response.Status.OK.statusCode) {
                if (status in 400..499) {
                    val code = try {
                        readEntity(CollectionProblemResponse::class.java).code
                    } catch (exception: ProcessingException) {
                        null
                    } ?: "COLLECTION_REJECTED"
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

    companion object {
        private const val HEAL_OPERATION_TYPE = "HEAL"
        private const val UPGRADE_OPERATION_TYPE = "UPGRADE"
    }
}
