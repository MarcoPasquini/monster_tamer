package it.uni.monstertamer.history.adapter.outbound.persistence.entity

import it.uni.monstertamer.history.application.port.outbound.ProcessedEventResult
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.Immutable
import java.time.Instant
import java.util.UUID

@Entity
@Immutable
@Table(name = "processed_events", schema = "encounter_history")
class ProcessedEventJpaEntity {
    @Id
    @Column(name = "event_id", nullable = false, updatable = false)
    lateinit var eventId: UUID

    @Column(name = "event_type", nullable = false, updatable = false, length = 80)
    lateinit var eventType: String

    @Column(name = "event_version", nullable = false, updatable = false)
    var eventVersion: Int = 1

    @Column(name = "encounter_id", nullable = false, updatable = false)
    lateinit var encounterId: UUID

    @Column(name = "settlement_id", nullable = false, updatable = false)
    lateinit var settlementId: UUID

    @Column(name = "payload_hash", nullable = false, updatable = false, length = 64)
    lateinit var payloadHash: String

    @Column(name = "correlation_id", updatable = false, length = 128)
    var correlationId: String? = null

    @Column(name = "causation_id", updatable = false, length = 128)
    var causationId: String? = null

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_result", nullable = false, updatable = false, length = 32)
    lateinit var processingResult: ProcessedEventResult

    @Column(name = "processed_at", nullable = false, updatable = false)
    lateinit var processedAt: Instant
}
