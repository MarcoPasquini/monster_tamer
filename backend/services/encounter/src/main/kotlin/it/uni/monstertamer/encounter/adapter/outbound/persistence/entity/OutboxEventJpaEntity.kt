package it.uni.monstertamer.encounter.adapter.outbound.persistence.entity

import it.uni.monstertamer.encounter.domain.model.OutboxStatus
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
@Table(name = "outbox_events", schema = "encounter")
class OutboxEventJpaEntity {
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
    lateinit var status: OutboxStatus

    @Column(name = "attempt_count", nullable = false)
    var attemptCount: Int = 0

    @Column(name = "next_attempt_at", nullable = false)
    lateinit var nextAttemptAt: Instant

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "published_at")
    var publishedAt: Instant? = null
}
