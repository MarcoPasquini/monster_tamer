package it.uni.monstertamer.economy.adapter.outbound.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Entity
@Table(name = "player_streaks", schema = "economy_progression")
class PlayerStreakJpaEntity {
    @Id
    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "current_streak", nullable = false)
    var currentStreak: Int = 1

    @Column(name = "last_game_date", nullable = false)
    lateinit var lastGameDate: LocalDate

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Entity
@Table(name = "daily_bonus_claims", schema = "economy_progression")
class DailyBonusClaimJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "game_date", nullable = false)
    lateinit var gameDate: LocalDate

    @Column(name = "streak_days", nullable = false)
    var streakDays: Int = 1

    @Column(name = "amount_coins", nullable = false)
    var amountCoins: Long = 0L

    @Column(name = "wallet_transaction_id", nullable = false)
    lateinit var walletTransactionId: UUID

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}

@Embeddable
class EconomyIdempotencyRecordId(
    @Column(name = "player_id", nullable = false)
    var playerId: UUID? = null,
    @Column(name = "operation_type", nullable = false, length = 48)
    var operationType: String? = null,
    @Column(name = "idempotency_key", nullable = false, length = 128)
    var idempotencyKey: String? = null,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EconomyIdempotencyRecordId) return false
        return playerId == other.playerId &&
            operationType == other.operationType &&
            idempotencyKey == other.idempotencyKey
    }

    override fun hashCode(): Int {
        var result = playerId?.hashCode() ?: 0
        result = 31 * result + (operationType?.hashCode() ?: 0)
        result = 31 * result + (idempotencyKey?.hashCode() ?: 0)
        return result
    }
}

@Entity
@Table(name = "economy_idempotency_records", schema = "economy_progression")
class EconomyIdempotencyRecordJpaEntity {
    @EmbeddedId
    lateinit var id: EconomyIdempotencyRecordId

    @Column(name = "request_fingerprint", nullable = false, length = 128)
    lateinit var requestFingerprint: String

    @Column(name = "claim_id", nullable = false)
    lateinit var claimId: UUID

    @Column(name = "response_balance_coins", nullable = false)
    var responseBalanceCoins: Long = 0L

    @Column(name = "already_claimed", nullable = false)
    var alreadyClaimed: Boolean = false

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}
