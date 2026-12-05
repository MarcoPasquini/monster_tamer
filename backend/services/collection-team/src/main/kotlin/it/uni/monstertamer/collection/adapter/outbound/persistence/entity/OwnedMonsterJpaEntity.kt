package it.uni.monstertamer.collection.adapter.outbound.persistence.entity

import it.uni.monstertamer.collection.domain.model.MonsterStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "owned_monsters", schema = "collection_team")
class OwnedMonsterJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "species_id", nullable = false)
    lateinit var speciesId: UUID

    @Column(name = "level", nullable = false)
    var level: Int = 1

    @Column(name = "current_hp", nullable = false)
    var currentHp: Int = 1

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    lateinit var status: MonsterStatus

    @Column(name = "knockdown_until")
    var knockdownUntil: Instant? = null

    @Column(name = "acquired_at", nullable = false)
    lateinit var acquiredAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant

    @Version
    @Column(name = "version", nullable = false)
    var version: Long = 0L
}
