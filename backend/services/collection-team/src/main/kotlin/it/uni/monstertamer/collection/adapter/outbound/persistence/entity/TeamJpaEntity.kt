package it.uni.monstertamer.collection.adapter.outbound.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.io.Serializable
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "teams", schema = "collection_team")
class TeamJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false, unique = true)
    lateinit var playerId: UUID

    @Column(name = "version", nullable = false)
    var version: Long = 1L

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Embeddable
class TeamSlotId(
    @Column(name = "team_id", nullable = false)
    var teamId: UUID? = null,
    @Column(name = "slot_position", nullable = false)
    var slotPosition: Int = 0,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TeamSlotId) return false
        return teamId == other.teamId && slotPosition == other.slotPosition
    }

    override fun hashCode(): Int = 31 * (teamId?.hashCode() ?: 0) + slotPosition
}

@Entity
@Table(name = "team_slots", schema = "collection_team")
class TeamSlotJpaEntity {
    @EmbeddedId
    lateinit var id: TeamSlotId

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "owned_monster_id", nullable = false)
    lateinit var ownedMonsterId: UUID
}
