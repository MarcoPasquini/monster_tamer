package it.uni.monstertamer.economy.adapter.outbound.persistence.mapper

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.DailyBonusClaimJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.PlayerStreakJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.PurchaseOperationJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.UpgradePurchaseOperationJpaEntity
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.PlayerStreak

internal object EconomyPersistenceMapper {
    fun toDomain(entity: DailyBonusClaimJpaEntity): DailyBonusClaim = DailyBonusClaim(
        id = entity.id,
        gameDate = entity.gameDate,
        streakDays = entity.streakDays,
        amountCoins = entity.amountCoins,
    )

    fun toDomain(entity: PlayerStreakJpaEntity): PlayerStreak = PlayerStreak(
        currentStreak = entity.currentStreak,
        lastGameDate = entity.lastGameDate,
    )

    fun toDomain(entity: PurchaseOperationJpaEntity): PurchaseOperation = PurchaseOperation(
        id = entity.id,
        playerId = entity.playerId,
        ownedMonsterId = entity.ownedMonsterId,
        potionTier = entity.potionTier,
        priceCoins = entity.priceCoins,
        healAmountHp = entity.healAmountHp,
        pricingRuleVersion = entity.pricingRuleVersion,
        idempotencyKey = entity.idempotencyKey,
        requestFingerprint = entity.requestFingerprint,
        status = entity.status,
        failureCode = entity.failureCode,
        responseBalanceCoins = entity.responseBalanceCoins,
        collectionOperationId = entity.collectionOperationId,
        healedAmountHp = entity.healedAmountHp,
        currentHp = entity.currentHp,
        maxHp = entity.maxHp,
    )

    fun toDomain(entity: UpgradePurchaseOperationJpaEntity): UpgradePurchaseOperation = UpgradePurchaseOperation(
        id = entity.id,
        playerId = entity.playerId,
        ownedMonsterId = entity.ownedMonsterId,
        successfulUpgradesBeforePurchase = entity.successfulUpgradesBeforePurchase,
        priceCoins = entity.priceCoins,
        pricingRuleVersion = entity.pricingRuleVersion,
        idempotencyKey = entity.idempotencyKey,
        requestFingerprint = entity.requestFingerprint,
        status = entity.status,
        failureCode = entity.failureCode,
        responseBalanceCoins = entity.responseBalanceCoins,
        collectionOperationId = entity.collectionOperationId,
        expectedLevel = entity.expectedLevel,
        newLevel = entity.newLevel,
    )
}
