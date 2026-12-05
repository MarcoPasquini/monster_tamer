package it.uni.monstertamer.collection.domain.policy

import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import it.uni.monstertamer.stats.ScaledStats

/**
 * Wraps the shared deterministic [MonsterStatScalingPolicy] for Collection & Team domain operations.
 */
object MonsterStatCalculator {
    const val MIN_LEVEL = MonsterStatScalingPolicy.MIN_LEVEL
    const val MAX_LEVEL = MonsterStatScalingPolicy.MAX_LEVEL
    private const val CAPTURE_HP_PERCENT = 25
    private const val PERCENT_DENOMINATOR = 100

    fun scale(baseStats: BaseStats, level: Int): ScaledStats {
        if (level !in MIN_LEVEL..MAX_LEVEL) {
            throw DomainRuleException(
                code = "INVALID_MONSTER_LEVEL",
                title = "Invalid monster level",
                message = "Monster level must be between $MIN_LEVEL and $MAX_LEVEL, was $level",
            )
        }
        return MonsterStatScalingPolicy.scale(baseStats, level)
    }

    fun captureHp(maxHp: Int): Int {
        if (maxHp <= 0) {
            throw DomainRuleException(
                code = "INVALID_MAX_HP",
                title = "Invalid maximum HP",
                message = "Monster maxHp must be positive, was $maxHp",
            )
        }
        return maxOf(1, (maxHp * CAPTURE_HP_PERCENT) / PERCENT_DENOMINATOR)
    }

    /**
     * Scales a living monster's current HP proportionally when its max HP changes across levels,
     * preserving the current HP percentage (rounded half-up) and guaranteeing at least 1 HP.
     */
    fun scaleHpProportionally(currentHp: Int, oldMaxHp: Int, newMaxHp: Int): Int {
        if (currentHp <= 0 || oldMaxHp <= 0 || newMaxHp <= 0) {
            throw DomainRuleException(
                code = "INVALID_HP_SCALING",
                title = "Invalid HP scaling input",
                message = "Proportional HP scaling requires positive currentHp ($currentHp), oldMaxHp ($oldMaxHp), and newMaxHp ($newMaxHp)",
            )
        }
        val scaled = ((currentHp.toLong() * newMaxHp.toLong()) + (oldMaxHp.toLong() / 2L)) / oldMaxHp.toLong()
        return scaled.coerceIn(1L, newMaxHp.toLong()).toInt()
    }
}
