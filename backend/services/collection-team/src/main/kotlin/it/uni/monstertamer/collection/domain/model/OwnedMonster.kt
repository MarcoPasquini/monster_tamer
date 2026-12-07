package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.policy.MonsterStatCalculator
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.ScaledStats
import java.time.Instant
import java.util.UUID

data class HealOutcome(
    val monster: OwnedMonster,
    val healedAmount: Int,
    val maxHp: Int,
)

data class OwnedMonster(
    val id: UUID,
    val playerId: UUID,
    val speciesId: UUID,
    val level: Int,
    val currentHp: Int,
    val status: MonsterStatus,
    val knockdownUntil: Instant?,
    val acquiredAt: Instant,
    val updatedAt: Instant,
    val version: Long = 0L,
) {
    init {
        if (level !in MonsterStatCalculator.MIN_LEVEL..MonsterStatCalculator.MAX_LEVEL) {
            throw DomainRuleException(
                code = "INVALID_MONSTER_LEVEL",
                title = "Invalid monster level",
                message = "Monster level must be between ${MonsterStatCalculator.MIN_LEVEL} and " +
                    "${MonsterStatCalculator.MAX_LEVEL}, was $level",
            )
        }
        if (currentHp < 0) {
            throw DomainValidationException("Monster currentHp cannot be negative, was $currentHp", "currentHp")
        }
        when (status) {
            MonsterStatus.KNOCKED_DOWN -> {
                if (currentHp != 0) {
                    throw DomainValidationException("Knocked-down monster must have 0 HP, was $currentHp", "currentHp")
                }
                if (knockdownUntil == null) {
                    throw DomainValidationException("Knocked-down monster must define knockdownUntil", "knockdownUntil")
                }
            }
            MonsterStatus.AVAILABLE -> {
                if (currentHp <= 0) {
                    throw DomainValidationException("Available monster must have positive HP, was $currentHp", "currentHp")
                }
                if (knockdownUntil != null) {
                    throw DomainValidationException("Available monster cannot have knockdownUntil", "knockdownUntil")
                }
            }
        }
        if (version < 0L) {
            throw DomainValidationException("Monster version cannot be negative, was $version", "version")
        }
    }

    fun scaledStats(baseStats: BaseStats): ScaledStats = MonsterStatCalculator.scale(baseStats, level)

    fun isEligibleForTeam(): Boolean = status == MonsterStatus.AVAILABLE && currentHp > 0

    fun isRecoveryDue(now: Instant): Boolean =
        status == MonsterStatus.KNOCKED_DOWN && knockdownUntil != null && !now.isBefore(knockdownUntil)

    fun recoverIfElapsed(baseStats: BaseStats, now: Instant): OwnedMonster {
        if (!isRecoveryDue(now)) {
            return this
        }
        val maxHp = scaledStats(baseStats).maxHp
        return copy(
            currentHp = maxHp,
            status = MonsterStatus.AVAILABLE,
            knockdownUntil = null,
            updatedAt = now,
        )
    }

    fun heal(healAmount: Int, baseStats: BaseStats, now: Instant): HealOutcome {
        if (healAmount <= 0) {
            throw DomainValidationException("Heal amount must be positive, was $healAmount", "healAmount")
        }
        if (status == MonsterStatus.KNOCKED_DOWN) {
            throw DomainRuleException(
                code = "MONSTER_KNOCKED_DOWN",
                title = "Monster cannot be healed while knocked down",
                message = "Monster '$id' is knocked down until '$knockdownUntil' and must complete its rest period",
            )
        }
        val maxHp = scaledStats(baseStats).maxHp
        if (currentHp >= maxHp) {
            throw DomainRuleException(
                code = "MONSTER_ALREADY_FULL_HP",
                title = "Monster is already at maximum HP",
                message = "Monster '$id' already has full HP ($maxHp/$maxHp)",
            )
        }
        val effectiveHealed = minOf(healAmount, maxHp - currentHp)
        val targetHp = currentHp + effectiveHealed
        return HealOutcome(
            monster = copy(currentHp = targetHp, updatedAt = now),
            healedAmount = effectiveHealed,
            maxHp = maxHp,
        )
    }

    fun upgradeLevel(baseStats: BaseStats, now: Instant): OwnedMonster {
        if (status == MonsterStatus.KNOCKED_DOWN) {
            throw DomainRuleException(
                code = "MONSTER_KNOCKED_DOWN",
                title = "Monster cannot be upgraded while knocked down",
                message = "Monster '$id' is knocked down until '$knockdownUntil' and must complete its rest period before upgrading",
            )
        }
        if (level >= MonsterStatCalculator.MAX_LEVEL) {
            throw DomainRuleException(
                code = "MAX_LEVEL_REACHED",
                title = "Maximum monster level reached",
                message = "Monster '$id' is already at maximum level ${MonsterStatCalculator.MAX_LEVEL}",
            )
        }
        val oldMaxHp = scaledStats(baseStats).maxHp
        val newLevel = level + 1
        val newMaxHp = MonsterStatCalculator.scale(baseStats, newLevel).maxHp
        val scaledHp = MonsterStatCalculator.scaleHpProportionally(currentHp, oldMaxHp, newMaxHp)
        return copy(
            level = newLevel,
            currentHp = scaledHp,
            updatedAt = now,
        )
    }

    fun upgradeToEncounterLevel(defeatedOpponentLevel: Int, baseStats: BaseStats, now: Instant): OwnedMonster {
        if (defeatedOpponentLevel !in (level + 1)..MonsterStatCalculator.MAX_LEVEL) {
            throw DomainRuleException(
                code = "INVALID_MONSTER_LEVEL",
                title = "Invalid encounter upgrade level",
                message = "Target level $defeatedOpponentLevel must be greater than current level $level and at most ${MonsterStatCalculator.MAX_LEVEL}",
            )
        }
        if (status == MonsterStatus.KNOCKED_DOWN) {
            return copy(
                level = defeatedOpponentLevel,
                updatedAt = now,
            )
        }
        val oldMaxHp = scaledStats(baseStats).maxHp
        val newMaxHp = MonsterStatCalculator.scale(baseStats, defeatedOpponentLevel).maxHp
        val scaledHp = MonsterStatCalculator.scaleHpProportionally(currentHp, oldMaxHp, newMaxHp)
        return copy(
            level = defeatedOpponentLevel,
            currentHp = scaledHp,
            updatedAt = now,
        )
    }

    fun applyBattleRemainingHp(remainingHp: Int, baseStats: BaseStats, now: Instant): OwnedMonster {
        val maxHp = scaledStats(baseStats).maxHp
        if (remainingHp !in 1..maxHp) {
            throw DomainRuleException(
                code = "INVALID_BATTLE_HP",
                title = "Invalid post-battle HP",
                message = "Remaining HP $remainingHp for surviving monster '$id' must be between 1 and $maxHp",
            )
        }
        return copy(
            currentHp = remainingHp,
            status = MonsterStatus.AVAILABLE,
            knockdownUntil = null,
            updatedAt = now,
        )
    }

    fun knockDown(restUntil: Instant, now: Instant): OwnedMonster {
        if (!restUntil.isAfter(now)) {
            throw DomainValidationException("knockdownUntil must be strictly after current timestamp", "knockdownUntil")
        }
        return copy(
            currentHp = 0,
            status = MonsterStatus.KNOCKED_DOWN,
            knockdownUntil = restUntil,
            updatedAt = now,
        )
    }

    companion object {
        fun createStarter(
            id: UUID,
            playerId: UUID,
            species: SpeciesCatalogEntry,
            now: Instant,
        ): OwnedMonster {
            val scaled = MonsterStatCalculator.scale(species.baseStats, MonsterStatCalculator.MIN_LEVEL)
            return OwnedMonster(
                id = id,
                playerId = playerId,
                speciesId = species.id,
                level = MonsterStatCalculator.MIN_LEVEL,
                currentHp = scaled.maxHp,
                status = MonsterStatus.AVAILABLE,
                knockdownUntil = null,
                acquiredAt = now,
                updatedAt = now,
                version = 0L,
            )
        }

        fun createCaptured(
            id: UUID,
            playerId: UUID,
            species: SpeciesCatalogEntry,
            level: Int,
            now: Instant,
        ): OwnedMonster {
            val scaled = MonsterStatCalculator.scale(species.baseStats, level)
            return OwnedMonster(
                id = id,
                playerId = playerId,
                speciesId = species.id,
                level = level,
                currentHp = MonsterStatCalculator.captureHp(scaled.maxHp),
                status = MonsterStatus.AVAILABLE,
                knockdownUntil = null,
                acquiredAt = now,
                updatedAt = now,
                version = 0L,
            )
        }
    }
}
