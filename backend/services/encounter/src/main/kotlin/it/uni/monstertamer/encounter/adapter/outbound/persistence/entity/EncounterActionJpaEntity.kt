package it.uni.monstertamer.encounter.adapter.outbound.persistence.entity

import it.uni.monstertamer.encounter.domain.model.ActionType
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
@Table(name = "encounter_actions", schema = "encounter")
class EncounterActionJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "encounter_id", nullable = false)
    lateinit var encounterId: UUID

    @Column(name = "sequence_number", nullable = false)
    var sequenceNumber: Int = 1

    @Column(name = "command_id", nullable = false)
    lateinit var commandId: UUID

    @Column(name = "idempotency_key", length = 128)
    var idempotencyKey: String? = null

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 24)
    lateinit var actionType: ActionType

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "action_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var actionPayloadJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "summary_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var summaryPayloadJson: String

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "state_after_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var stateAfterPayloadJson: String

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}
