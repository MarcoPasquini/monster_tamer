package it.uni.monstertamer.catalog.adapter.outbound.persistence.entity

import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.IdClass
import jakarta.persistence.Table
import java.io.Serializable
import java.math.BigDecimal

open class TypeEffectivenessKey(
    open var attackingType: ElementType? = null,
    open var defendingType: ElementType? = null,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TypeEffectivenessKey) return false
        return attackingType == other.attackingType && defendingType == other.defendingType
    }

    override fun hashCode(): Int {
        var result = attackingType?.hashCode() ?: 0
        result = 31 * result + (defendingType?.hashCode() ?: 0)
        return result
    }

    companion object {
        private const val serialVersionUID: Long = 1L
    }
}

@Entity
@IdClass(TypeEffectivenessKey::class)
@Table(name = "type_effectiveness", schema = "monster_catalog")
class TypeEffectivenessJpaEntity {
    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "attacking_type", nullable = false, length = 16)
    lateinit var attackingType: ElementType

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "defending_type", nullable = false, length = 16)
    lateinit var defendingType: ElementType

    @Column(name = "multiplier", nullable = false, precision = 4, scale = 2)
    lateinit var multiplier: BigDecimal
}
