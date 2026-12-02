package it.uni.monstertamer.iam.adapter.outbound.persistence.entity

import it.uni.monstertamer.iam.domain.model.AccountStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "accounts", schema = "iam")
class AccountJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "normalized_username", nullable = false, unique = true, length = 32)
    lateinit var normalizedUsername: String

    @Column(name = "password_hash", nullable = false, length = 60)
    lateinit var passwordHash: String

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    lateinit var status: AccountStatus

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}
