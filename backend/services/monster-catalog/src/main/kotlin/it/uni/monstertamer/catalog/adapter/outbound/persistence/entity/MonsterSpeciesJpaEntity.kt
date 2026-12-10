package it.uni.monstertamer.catalog.adapter.outbound.persistence.entity

import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.OneToMany
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "monster_species", schema = "monster_catalog")
class MonsterSpeciesJpaEntity {
    @Id
    lateinit var id: UUID

    @Column(name = "code", nullable = false, unique = true, length = 64)
    lateinit var code: String

    @Column(name = "name", nullable = false, unique = true, length = 100)
    lateinit var name: String

    @Enumerated(EnumType.STRING)
    @Column(name = "element_type", nullable = false, length = 16)
    lateinit var elementType: ElementType

    @Column(name = "description", nullable = false, length = 500)
    lateinit var description: String

    @Column(name = "image_key", nullable = false, length = 255)
    lateinit var imageKey: String

    @Column(name = "ascii_art_key", nullable = false, length = 255)
    lateinit var asciiArtKey: String

    @Column(name = "base_hp", nullable = false)
    var baseHp: Int = 0

    @Column(name = "base_attack", nullable = false)
    var baseAttack: Int = 0

    @Column(name = "base_speed", nullable = false)
    var baseSpeed: Int = 0

    @OneToMany(mappedBy = "species", fetch = FetchType.LAZY)
    @OrderBy("slotOrder ASC")
    var abilities: MutableList<SpeciesAbilityJpaEntity> = mutableListOf()
}
