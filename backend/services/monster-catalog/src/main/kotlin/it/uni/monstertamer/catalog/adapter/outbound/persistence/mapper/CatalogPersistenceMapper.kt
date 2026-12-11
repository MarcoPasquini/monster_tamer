package it.uni.monstertamer.catalog.adapter.outbound.persistence.mapper

import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.AbilityJpaEntity
import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.MonsterSpeciesJpaEntity
import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.TypeEffectivenessJpaEntity
import it.uni.monstertamer.catalog.domain.model.Ability
import it.uni.monstertamer.catalog.domain.model.MonsterSpecies
import it.uni.monstertamer.catalog.domain.model.SpeciesStats
import it.uni.monstertamer.catalog.domain.model.TypeEffectiveness

object CatalogPersistenceMapper {
    fun toDomain(entity: AbilityJpaEntity): Ability = Ability(
        id = entity.id,
        code = entity.code,
        name = entity.name,
        type = entity.elementType,
        power = entity.power,
        accuracy = entity.accuracy,
        description = entity.description,
    )

    fun toDomain(entity: MonsterSpeciesJpaEntity): MonsterSpecies = MonsterSpecies(
        id = entity.id,
        code = entity.code,
        name = entity.name,
        type = entity.elementType,
        description = entity.description,
        imageKey = entity.imageKey,
        asciiArtKey = entity.asciiArtKey,
        baseStats = SpeciesStats(
            hp = entity.baseHp,
            attack = entity.baseAttack,
            speed = entity.baseSpeed,
        ),
        abilities = entity.abilities
            .sortedBy { it.slotOrder }
            .map { toDomain(it.ability) },
    )

    fun toDomain(entity: TypeEffectivenessJpaEntity): TypeEffectiveness = TypeEffectiveness(
        attackingType = entity.attackingType,
        defendingType = entity.defendingType,
        multiplier = entity.multiplier.toDouble(),
    )
}
