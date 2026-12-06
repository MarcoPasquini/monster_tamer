package it.uni.monstertamer.encounter.domain.policy

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.stats.MonsterStatScalingPolicy

object OpponentSelectionPolicy {
    fun selectSpecies(
        availableSpecies: List<SpeciesCatalogSnapshot>,
        randomSource: DomainRandomSource,
    ): SpeciesCatalogSnapshot {
        if (availableSpecies.isEmpty()) {
            throw DomainValidationException("Cannot select an opponent from an empty species catalog", "species")
        }
        val ordered = availableSpecies.sortedBy { it.code }
        val index = randomSource.nextInt(ordered.size)
        return ordered[index]
    }

    fun buildOpponentSnapshot(
        species: SpeciesCatalogSnapshot,
        teamLevels: List<Int>,
        threshold: Int,
    ): OpponentSnapshot {
        val opponentLevel = OpponentLevelPolicy.calculateOpponentLevel(teamLevels, threshold)
        val scaled = MonsterStatScalingPolicy.scale(species.baseStats, opponentLevel)
        return OpponentSnapshot(
            speciesId = species.id,
            speciesCode = species.code,
            speciesName = species.name,
            elementType = species.type,
            description = species.description,
            imageUrl = species.imageUrl,
            level = opponentLevel,
            threshold = threshold,
            maxHp = scaled.maxHp,
            attack = scaled.attack,
            speed = scaled.speed,
            abilities = species.abilities,
        )
    }
}
