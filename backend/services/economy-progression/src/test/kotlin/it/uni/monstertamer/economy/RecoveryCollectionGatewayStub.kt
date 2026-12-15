package it.uni.monstertamer.economy

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealPrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionPurchaseGateway
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradePrevalidation
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Alternative
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@Alternative
@ApplicationScoped
class RecoveryCollectionGatewayStub : CollectionPurchaseGateway, CollectionUpgradeGateway {
    override fun prevalidateHeal(playerId: UUID, ownedMonsterId: UUID, healAmountHp: Int): CollectionHealPrevalidation {
        prevalidateHealRejection?.let { throw it }
        return CollectionHealPrevalidation(true, 50, 100)
    }

    override fun applyHeal(
        playerId: UUID,
        ownedMonsterId: UUID,
        healAmountHp: Int,
        idempotencyKey: String,
    ): CollectionHealResult {
        healApplyCalls.incrementAndGet()
        if (failHealApplyOnce) {
            failHealApplyOnce = false
            throw CollectionUnavailableException()
        }
        applyHealRejection?.let { throw it }
        return CollectionHealResult(UUID.randomUUID(), healAmountHp, 50 + healAmountHp, 100)
    }

    override fun prevalidateUpgrade(playerId: UUID, ownedMonsterId: UUID): CollectionUpgradePrevalidation {
        prevalidateUpgradeRejection?.let { throw it }
        return CollectionUpgradePrevalidation(true, 1, null)
    }

    override fun applyUpgrade(
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedLevel: Int,
        idempotencyKey: String,
    ): CollectionUpgradeResult {
        upgradeApplyCalls.incrementAndGet()
        if (failUpgradeApplyOnce) {
            failUpgradeApplyOnce = false
            throw CollectionUnavailableException()
        }
        applyUpgradeRejection?.let { throw it }
        return CollectionUpgradeResult(UUID.randomUUID(), expectedLevel + 1)
    }

    companion object {
        var failHealApplyOnce = false
        var failUpgradeApplyOnce = false
        var prevalidateHealRejection: CollectionPurchaseRejectedException? = null
        var prevalidateUpgradeRejection: CollectionPurchaseRejectedException? = null
        var applyHealRejection: CollectionPurchaseRejectedException? = null
        var applyUpgradeRejection: CollectionPurchaseRejectedException? = null
        val healApplyCalls = AtomicInteger(0)
        val upgradeApplyCalls = AtomicInteger(0)

        fun reset() {
            failHealApplyOnce = false
            failUpgradeApplyOnce = false
            prevalidateHealRejection = null
            prevalidateUpgradeRejection = null
            applyHealRejection = null
            applyUpgradeRejection = null
            healApplyCalls.set(0)
            upgradeApplyCalls.set(0)
        }
    }
}
