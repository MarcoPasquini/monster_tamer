package it.uni.monstertamer.history.adapter.outbound.persistence.entity

import it.uni.monstertamer.history.domain.model.AcquisitionOutcome
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.Immutable
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Immutable
@Table(name = "encounter_history_entries", schema = "encounter_history")
class EncounterHistoryEntryJpaEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    lateinit var id: UUID

    @Column(name = "encounter_id", nullable = false, updatable = false)
    lateinit var encounterId: UUID

    @Column(name = "settlement_id", nullable = false, updatable = false)
    lateinit var settlementId: UUID

    @Column(name = "player_id", nullable = false, updatable = false)
    lateinit var playerId: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, updatable = false, length = 16)
    lateinit var outcome: EncounterOutcome

    @Column(name = "completed_at", nullable = false, updatable = false)
    lateinit var completedAt: Instant

    @Column(name = "settled_at", nullable = false, updatable = false)
    lateinit var settledAt: Instant

    @Column(name = "recorded_at", nullable = false, updatable = false)
    lateinit var recordedAt: Instant

    @Column(name = "total_turns", nullable = false, updatable = false)
    var totalTurns: Int = 1

    @Column(name = "threshold", nullable = false, updatable = false)
    var threshold: Int = 0

    @Column(name = "coins_earned", nullable = false, updatable = false)
    var coinsEarned: Long = 0L

    @Column(name = "base_coins", nullable = false, updatable = false)
    var baseCoins: Long = 0L

    @Column(name = "duplicate_bonus_coins", nullable = false, updatable = false)
    var duplicateBonusCoins: Long = 0L

    @Column(name = "wallet_transaction_id", updatable = false)
    var walletTransactionId: UUID? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "acquisition_outcome", nullable = false, updatable = false, length = 32)
    lateinit var acquisitionOutcome: AcquisitionOutcome

    @Column(name = "opponent_species_id", nullable = false, updatable = false)
    lateinit var opponentSpeciesId: UUID

    @Column(name = "opponent_species_name", nullable = false, updatable = false, length = 120)
    lateinit var opponentSpeciesName: String

    @Column(name = "opponent_level", nullable = false, updatable = false)
    var opponentLevel: Int = 1

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "opponent_snapshot", nullable = false, updatable = false, columnDefinition = "jsonb")
    lateinit var opponentSnapshotJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "team_snapshot", nullable = false, updatable = false, columnDefinition = "jsonb")
    lateinit var teamSnapshotJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "consequences_snapshot", nullable = false, updatable = false, columnDefinition = "jsonb")
    lateinit var consequencesSnapshotJson: String
}
