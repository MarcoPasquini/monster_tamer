package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.InvalidUpgradeRequestException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseInProgressException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteUnavailableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.LevelUpgradePricing
import it.uni.monstertamer.economy.application.result.LevelUpgradeQuoteResult
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class GetLevelUpgradeQuoteUseCase(
    private val pricing: LevelUpgradePricing,
    private val collectionGateway: CollectionUpgradeGateway,
    private val transactions: UpgradePurchaseTransactions,
) {
    fun execute(playerId: UUID, rawOwnedMonsterId: String?): LevelUpgradeQuoteResult {
        val ownedMonsterId = parseMonsterId(rawOwnedMonsterId)
        val prevalidation = try {
            collectionGateway.prevalidateUpgrade(playerId, ownedMonsterId)
        } catch (exception: CollectionPurchaseRejectedException) {
            if (exception.status == 401 || exception.status == 403) {
                throw UpgradeQuoteUnavailableException(exception)
            }
            throw UpgradePurchaseRejectedException(exception.code)
        } catch (exception: CollectionUnavailableException) {
            throw UpgradeQuoteUnavailableException(exception)
        }
        if (!prevalidation.eligible) {
            throw UpgradePurchaseRejectedException(prevalidation.rejectionCode ?: "MONSTER_NOT_ELIGIBLE")
        }
        if (prevalidation.currentLevel < 1) {
            throw UpgradeQuoteUnavailableException()
        }

        val state = transactions.pricingState(playerId, ownedMonsterId)
        if (state.purchaseInProgress) {
            throw UpgradePurchaseInProgressException()
        }
        val rule = pricing.rule()
        return LevelUpgradeQuoteResult(
            ownedMonsterId = ownedMonsterId,
            currentLevel = prevalidation.currentLevel,
            priceCoins = rule.priceAfter(state.successfulUpgrades),
            successfulUpgradeCount = state.successfulUpgrades,
            pricingRuleVersion = rule.version,
        )
    }

    private fun parseMonsterId(value: String?): UUID {
        val canonicalUuid = value?.trim()?.takeIf(CANONICAL_UUID_PATTERN::matches)
            ?: throw InvalidUpgradeRequestException("ownedMonsterId")
        return try {
            UUID.fromString(canonicalUuid)
        } catch (_: IllegalArgumentException) {
            throw InvalidUpgradeRequestException("ownedMonsterId")
        }
    }

    companion object {
        private val CANONICAL_UUID_PATTERN = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
        )
    }
}
