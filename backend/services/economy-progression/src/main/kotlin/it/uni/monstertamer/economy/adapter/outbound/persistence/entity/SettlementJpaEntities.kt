package it.uni.monstertamer.economy.adapter.outbound.persistence.entity

import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "encounter_settlements", schema = "economy_progression")
class EncounterSettlementJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "encounter_id", nullable = false, unique = true)
    lateinit var encounterId: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "completion_event_id", nullable = false)
    lateinit var completionEventId: UUID

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    lateinit var status: SettlementStatus

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "event_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var eventPayloadJson: String

    @Column(name = "encounter_completed_at", nullable = false)
    lateinit var encounterCompletedAt: Instant

    @Column(name = "correlation_id", nullable = false, length = 128)
    lateinit var correlationId: String

    @Column(name = "causation_id", length = 128)
    var causationId: String? = null

    @Column(name = "reward_coins_per_max_hp", nullable = false)
    var rewardCoinsPerMaxHp: Long = 1L

    @Column(name = "reward_threshold_increment_percent", nullable = false)
    var rewardThresholdIncrementPercent: Int = 25

    @Column(name = "reward_duplicate_bonus_percent", nullable = false)
    var rewardDuplicateBonusPercent: Int = 50

    @Column(name = "reward_rule_version", nullable = false, length = 64)
    lateinit var rewardRuleVersion: String

    @Column(name = "base_reward_coins")
    var baseRewardCoins: Long? = null

    @Column(name = "duplicate_bonus_coins")
    var duplicateBonusCoins: Long? = null

    @Column(name = "collection_operation_id")
    var collectionOperationId: UUID? = null

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "consequence_payload", columnDefinition = "jsonb")
    var consequencePayloadJson: String? = null

    @Column(name = "wallet_transaction_id")
    var walletTransactionId: UUID? = null

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_payload", columnDefinition = "jsonb")
    var resultPayloadJson: String? = null

    @Column(name = "failure_code", length = 64)
    var failureCode: String? = null

    @Column(name = "recovery_attempts", nullable = false)
    var recoveryAttempts: Int = 0

    @Column(name = "next_attempt_at")
    var nextAttemptAt: Instant? = null

    @Column(name = "lease_until")
    var leaseUntil: Instant? = null

    @Column(name = "last_error", length = 128)
    var lastError: String? = null

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Entity
@Table(name = "settlement_processed_events", schema = "economy_progression")
class SettlementProcessedEventJpaEntity {
    @Id
    @Column(name = "event_id", nullable = false)
    lateinit var eventId: UUID

    @Column(name = "settlement_id", nullable = false)
    lateinit var settlementId: UUID

    @Column(name = "processed_at", nullable = false)
    lateinit var processedAt: Instant
}

enum class EconomyOutboxStatus {
    PENDING,
    PUBLISHED,
    FAILED,
}

@Entity
@Table(name = "economy_outbox_events", schema = "economy_progression")
class EconomyOutboxEventJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "aggregate_id", nullable = false)
    lateinit var aggregateId: UUID

    @Column(name = "event_type", nullable = false, length = 80)
    lateinit var eventType: String

    @Column(name = "event_version", nullable = false)
    var eventVersion: Int = 1

    @Column(name = "correlation_id", length = 128)
    var correlationId: String? = null

    @Column(name = "causation_id", length = 128)
    var causationId: String? = null

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    lateinit var payloadJson: String

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    lateinit var status: EconomyOutboxStatus

    @Column(name = "attempt_count", nullable = false)
    var attemptCount: Int = 0

    @Column(name = "next_attempt_at", nullable = false)
    lateinit var nextAttemptAt: Instant

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "published_at")
    var publishedAt: Instant? = null
}
