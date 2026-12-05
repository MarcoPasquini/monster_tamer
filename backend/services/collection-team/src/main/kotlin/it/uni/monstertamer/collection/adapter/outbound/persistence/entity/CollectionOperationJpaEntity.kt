package it.uni.monstertamer.collection.adapter.outbound.persistence.entity

import it.uni.monstertamer.collection.domain.model.CollectionOperationType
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
@Table(name = "collection_operations", schema = "collection_team")
class CollectionOperationJpaEntity {
    @Id
    lateinit var id: UUID

    @Enumerated(EnumType.STRING)
    @Column(name = "operation_type", nullable = false, length = 40)
    lateinit var operationType: CollectionOperationType

    @Column(name = "operation_key", nullable = false, length = 160)
    lateinit var operationKey: String

    @Column(name = "idempotency_key", length = 160)
    var idempotencyKey: String? = null

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Column(name = "response_status", nullable = false)
    var responseStatus: Int = 200

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_payload", nullable = false, columnDefinition = "jsonb")
    lateinit var responsePayload: String

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}
