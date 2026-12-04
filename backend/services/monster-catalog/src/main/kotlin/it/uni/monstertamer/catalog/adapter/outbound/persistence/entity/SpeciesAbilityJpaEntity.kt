package it.uni.monstertamer.catalog.adapter.outbound.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.io.Serializable
import java.util.UUID

open class SpeciesAbilityKey(
    open var speciesId: UUID? = null,
    open var abilityId: UUID? = null,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SpeciesAbilityKey) return false
        return speciesId == other.speciesId && abilityId == other.abilityId
    }

    override fun hashCode(): Int {
        var result = speciesId?.hashCode() ?: 0
        result = 31 * result + (abilityId?.hashCode() ?: 0)
        return result
    }

    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

@Entity
@IdClass(SpeciesAbilityKey::class)
@Table(name = "species_abilities", schema = "monster_catalog")
class SpeciesAbilityJpaEntity {
    @Id
    @Column(name = "species_id", nullable = false)
    lateinit var speciesId: UUID

    @Id
    @Column(name = "ability_id", nullable = false)
    lateinit var abilityId: UUID

    @Column(name = "slot_order", nullable = false)
    var slotOrder: Int = 0

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "species_id", insertable = false, updatable = false)
    lateinit var species: MonsterSpeciesJpaEntity

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ability_id", insertable = false, updatable = false)
    lateinit var ability: AbilityJpaEntity
}
