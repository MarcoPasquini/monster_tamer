package it.uni.monstertamer.encounter.adapter.outbound.persistence.entity

import it.uni.monstertamer.encounter.domain.model.OptionSetStatus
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
@Table(name = "encounter_option_sets", schema = "encounter")
class EncounterOptionSetJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    lateinit var status: OptionSetStatus

    @Column(name = "locked_species_id", nullable = false)
    lateinit var lockedSpeciesId: UUID

    @Column(name = "locked_threshold", nullable = false)
    var lockedThreshold: Int = 0

    @Column(name = "team_levels_fingerprint", nullable = false, length = 32)
    lateinit var teamLevelsFingerprint: String

    @Column(name = "team_version", nullable = false)
    var teamVersion: Long = 0L

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "option_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var optionPayload: String

    @Column(name = "idempotency_key", length = 128)
    var idempotencyKey: String? = null

    @Column(name = "request_fingerprint", length = 64)
    var requestFingerprint: String? = null

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}
