package it.uni.monstertamer.profile.adapter.outbound.persistence.entity

import it.uni.monstertamer.profile.domain.model.ElementAffinity
import it.uni.monstertamer.profile.domain.model.FriendshipStatus
import it.uni.monstertamer.profile.domain.model.InitializationStatus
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
@Table(name = "avatars", schema = "player_profile")
class AvatarJpaEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    lateinit var id: UUID

    @Column(name = "code", nullable = false, length = 64)
    lateinit var code: String

    @Column(name = "name", nullable = false, length = 100)
    lateinit var name: String

    @Column(name = "image_key", nullable = false, length = 128)
    lateinit var imageKey: String

    @Column(name = "active", nullable = false)
    var active: Boolean = true

    @Column(name = "sort_order", nullable = false)
    var sortOrder: Int = 0

    @Column(name = "created_at", nullable = false, updatable = false)
    lateinit var createdAt: Instant
}

@Entity
@Table(name = "factions", schema = "player_profile")
class FactionJpaEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    lateinit var id: UUID

    @Column(name = "code", nullable = false, length = 64)
    lateinit var code: String

    @Column(name = "name", nullable = false, length = 100)
    lateinit var name: String

    @Column(name = "description", nullable = false, length = 500)
    lateinit var description: String

    @Enumerated(EnumType.STRING)
    @Column(name = "affinity_element", nullable = false, length = 32)
    lateinit var affinityElement: ElementAffinity

    @Column(name = "active", nullable = false)
    var active: Boolean = true

    @Column(name = "sort_order", nullable = false)
    var sortOrder: Int = 0

    @Column(name = "created_at", nullable = false, updatable = false)
    lateinit var createdAt: Instant
}

@Entity
@Table(name = "player_profiles", schema = "player_profile")
class PlayerProfileJpaEntity {
    @Id
    @Column(name = "player_id", nullable = false, updatable = false)
    lateinit var playerId: UUID

    @Column(name = "display_name", length = 32)
    var displayName: String? = null

    @Column(name = "normalized_display_name", length = 32)
    var normalizedDisplayName: String? = null

    @Column(name = "avatar_id")
    var avatarId: UUID? = null

    @Column(name = "faction_id")
    var factionId: UUID? = null

    @Column(name = "timezone", nullable = false, length = 64)
    lateinit var timezone: String

    @Column(name = "initialized", nullable = false)
    var initialized: Boolean = false

    @Column(name = "initialized_at")
    var initializedAt: Instant? = null

    @Column(name = "version", nullable = false)
    var version: Long = 0L

    @Column(name = "created_at", nullable = false, updatable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Entity
@Table(name = "game_initializations", schema = "player_profile")
class GameInitializationJpaEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false, updatable = false)
    lateinit var playerId: UUID

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
    lateinit var idempotencyKey: String

    @Column(name = "request_fingerprint", nullable = false, updatable = false, length = 64)
    lateinit var requestFingerprint: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "starter_species_ids", nullable = false, columnDefinition = "jsonb")
    lateinit var starterSpeciesIdsJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "requested_profile_json", columnDefinition = "jsonb")
    var requestedProfileJson: String? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    lateinit var status: InitializationStatus

    @Column(name = "starter_operation_id")
    var starterOperationId: UUID? = null

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "starter_result_json", columnDefinition = "jsonb")
    var starterResultJson: String? = null

    @Column(name = "wallet_operation_id")
    var walletOperationId: UUID? = null

    @Column(name = "wallet_balance_coins")
    var walletBalanceCoins: Long? = null

    @Column(name = "attempt_count", nullable = false)
    var attemptCount: Int = 0

    @Column(name = "lease_token")
    var leaseToken: UUID? = null

    @Column(name = "lease_until")
    var leaseUntil: Instant? = null

    @Column(name = "next_attempt_at")
    var nextAttemptAt: Instant? = null

    @Column(name = "failure_code", length = 64)
    var failureCode: String? = null

    @Column(name = "failure_reason", length = 500)
    var failureReason: String? = null

    @Column(name = "created_at", nullable = false, updatable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Column(name = "completed_at")
    var completedAt: Instant? = null
}

@Entity
@Table(name = "friendships", schema = "player_profile")
class FriendshipJpaEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    lateinit var id: UUID

    @Column(name = "player_low_id", nullable = false, updatable = false)
    lateinit var playerLowId: UUID

    @Column(name = "player_high_id", nullable = false, updatable = false)
    lateinit var playerHighId: UUID

    @Column(name = "requester_id", nullable = false, updatable = false)
    lateinit var requesterId: UUID

    @Column(name = "addressee_id", nullable = false, updatable = false)
    lateinit var addresseeId: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    lateinit var status: FriendshipStatus

    @Column(name = "created_at", nullable = false, updatable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Column(name = "accepted_at")
    var acceptedAt: Instant? = null
}
