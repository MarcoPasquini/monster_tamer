package it.uni.monstertamer.economy.adapter.outbound.persistence.entity

import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.domain.model.PotionTier
import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "purchase_operations", schema = "economy_progression")
class PurchaseOperationJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "operation_type", nullable = false, length = 32)
    lateinit var operationType: String

    @Column(name = "owned_monster_id", nullable = false)
    lateinit var ownedMonsterId: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "potion_tier", nullable = false, length = 16)
    lateinit var potionTier: PotionTier

    @Column(name = "price_coins", nullable = false)
    var priceCoins: Long = 0L

    @Column(name = "heal_amount_hp", nullable = false)
    var healAmountHp: Int = 0

    @Column(name = "pricing_rule_version", nullable = false, length = 64)
    lateinit var pricingRuleVersion: String

    @Column(name = "idempotency_key", nullable = false, length = 128)
    lateinit var idempotencyKey: String

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    lateinit var status: PurchaseOperationStatus

    @Column(name = "failure_code", length = 64)
    var failureCode: String? = null

    @Column(name = "response_balance_coins")
    var responseBalanceCoins: Long? = null

    @Column(name = "collection_operation_id")
    var collectionOperationId: UUID? = null

    @Column(name = "healed_amount_hp")
    var healedAmountHp: Int? = null

    @Column(name = "current_hp")
    var currentHp: Int? = null

    @Column(name = "max_hp")
    var maxHp: Int? = null

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Column(name = "recovery_attempts", nullable = false)
    var recoveryAttempts: Int = 0

    @Column(name = "next_attempt_at")
    var nextAttemptAt: Instant? = null

    @Column(name = "lease_until")
    var leaseUntil: Instant? = null

    @Column(name = "last_error", length = 128)
    var lastError: String? = null
}

@Embeddable
class MonsterUpgradePricingId(
    @Column(name = "player_id", nullable = false)
    var playerId: UUID? = null,
    @Column(name = "owned_monster_id", nullable = false)
    var ownedMonsterId: UUID? = null,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MonsterUpgradePricingId) return false
        return playerId == other.playerId && ownedMonsterId == other.ownedMonsterId
    }

    override fun hashCode(): Int =
        31 * (playerId?.hashCode() ?: 0) + (ownedMonsterId?.hashCode() ?: 0)
}

@Entity
@Table(name = "monster_upgrade_pricing", schema = "economy_progression")
class MonsterUpgradePricingJpaEntity {
    @EmbeddedId
    lateinit var id: MonsterUpgradePricingId

    @Column(name = "successful_upgrades", nullable = false)
    var successfulUpgrades: Int = 0

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Entity
@Table(name = "upgrade_purchase_operations", schema = "economy_progression")
class UpgradePurchaseOperationJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "owned_monster_id", nullable = false)
    lateinit var ownedMonsterId: UUID

    @Column(name = "successful_upgrades_before_purchase", nullable = false)
    var successfulUpgradesBeforePurchase: Int = 0

    @Column(name = "price_coins", nullable = false)
    var priceCoins: Long = 0L

    @Column(name = "pricing_rule_version", nullable = false, length = 64)
    lateinit var pricingRuleVersion: String

    @Column(name = "idempotency_key", nullable = false, length = 128)
    lateinit var idempotencyKey: String

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    lateinit var status: PurchaseOperationStatus

    @Column(name = "failure_code", length = 64)
    var failureCode: String? = null

    @Column(name = "response_balance_coins")
    var responseBalanceCoins: Long? = null

    @Column(name = "collection_operation_id")
    var collectionOperationId: UUID? = null

    @Column(name = "expected_level")
    var expectedLevel: Int? = null

    @Column(name = "new_level")
    var newLevel: Int? = null

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Column(name = "recovery_attempts", nullable = false)
    var recoveryAttempts: Int = 0

    @Column(name = "next_attempt_at")
    var nextAttemptAt: Instant? = null

    @Column(name = "lease_until")
    var leaseUntil: Instant? = null

    @Column(name = "last_error", length = 128)
    var lastError: String? = null
}
