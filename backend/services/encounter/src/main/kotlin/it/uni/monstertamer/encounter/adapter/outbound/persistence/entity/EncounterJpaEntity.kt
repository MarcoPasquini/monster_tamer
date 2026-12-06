package it.uni.monstertamer.encounter.adapter.outbound.persistence.entity

import it.uni.monstertamer.encounter.domain.model.EncounterPhase
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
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
@Table(name = "encounters", schema = "encounter")
class EncounterJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "option_set_id", nullable = false)
    lateinit var optionSetId: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    lateinit var status: EncounterStatus

    @Enumerated(EnumType.STRING)
    @Column(name = "phase", nullable = false, length = 32)
    lateinit var phase: EncounterPhase

    @Column(name = "version", nullable = false)
    var version: Long = 1L

    @Column(name = "turn_number", nullable = false)
    var turnNumber: Int = 1

    @Column(name = "next_action_sequence", nullable = false)
    var nextActionSequence: Int = 1

    @Column(name = "threshold", nullable = false)
    var threshold: Int = 0

    @Column(name = "active_monster_id", nullable = false)
    lateinit var activeMonsterId: UUID

    @Column(name = "flight_penalty_monster_id")
    var flightPenaltyMonsterId: UUID? = null

    @Column(name = "start_idempotency_key", nullable = false, length = 128)
    lateinit var startIdempotencyKey: String

    @Column(name = "start_fingerprint", nullable = false, length = 64)
    lateinit var startFingerprint: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "team_snapshot", nullable = false, columnDefinition = "jsonb")
    lateinit var teamSnapshotJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "opponent_snapshot", nullable = false, columnDefinition = "jsonb")
    lateinit var opponentSnapshotJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "battle_state", nullable = false, columnDefinition = "jsonb")
    lateinit var battleStateJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "last_turn_summary", columnDefinition = "jsonb")
    var lastTurnSummaryJson: String? = null

    @Column(name = "started_at", nullable = false)
    lateinit var startedAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Column(name = "completed_at")
    var completedAt: Instant? = null
}
