package it.uni.monstertamer.catalog.adapter.outbound.persistence.entity

import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "abilities", schema = "monster_catalog")
class AbilityJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "code", nullable = false, unique = true, length = 64)
    lateinit var code: String

    @Column(name = "name", nullable = false, unique = true, length = 100)
    lateinit var name: String

    @Enumerated(EnumType.STRING)
    @Column(name = "element_type", nullable = false, length = 16)
    lateinit var elementType: ElementType

    @Column(name = "power", nullable = false)
    var power: Int = 0

    @Column(name = "accuracy", nullable = false)
    var accuracy: Int = 0

    @Column(name = "description", nullable = false, length = 500)
    lateinit var description: String
}
