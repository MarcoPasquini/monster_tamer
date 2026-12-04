package it.uni.monstertamer.stats

/**
 * Contract for deterministic level-based scaling of species base statistics.
 */
interface StatScalingPolicy {
    fun scale(baseStats: BaseStats, level: Int): ScaledStats
}

/**
 * Deterministic integer-arithmetic scaling policy shared by collection-team-service
 * and encounter-service so monster max HP, attack, and speed match identically across contexts.
 *
 * Formula per level above 1:
 * - maxHp = baseHp + (baseHp * 15 * (level - 1)) / 100 + 4 * (level - 1)
 * - attack = baseAttack + (baseAttack * 10 * (level - 1)) / 100 + 2 * (level - 1)
 * - speed = baseSpeed + (baseSpeed * 10 * (level - 1)) / 100 + 2 * (level - 1)
 */
object MonsterStatScalingPolicy : StatScalingPolicy {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 100
    const val HP_GROWTH_PERCENT_PER_LEVEL = 15
    const val HP_FLAT_PER_LEVEL = 4
    const val STAT_GROWTH_PERCENT_PER_LEVEL = 10
    const val STAT_FLAT_PER_LEVEL = 2
    private const val PERCENT_DENOMINATOR = 100L

    override fun scale(baseStats: BaseStats, level: Int): ScaledStats {
        require(level in MIN_LEVEL..MAX_LEVEL) {
            "Level must be between $MIN_LEVEL and $MAX_LEVEL, was $level"
        }
        return ScaledStats(
            level = level,
            maxHp = scaleStat(baseStats.hp, level, HP_GROWTH_PERCENT_PER_LEVEL, HP_FLAT_PER_LEVEL),
            attack = scaleStat(baseStats.attack, level, STAT_GROWTH_PERCENT_PER_LEVEL, STAT_FLAT_PER_LEVEL),
            speed = scaleStat(baseStats.speed, level, STAT_GROWTH_PERCENT_PER_LEVEL, STAT_FLAT_PER_LEVEL),
        )
    }

    private fun scaleStat(
        baseValue: Int,
        level: Int,
        growthPercentPerLevel: Int,
        flatPerLevel: Int,
    ): Int {
        val levelsAboveOne = (level - 1).toLong()
        val proportionalIncrease = (baseValue.toLong() * growthPercentPerLevel * levelsAboveOne) / PERCENT_DENOMINATOR
        val flatIncrease = flatPerLevel.toLong() * levelsAboveOne
        val scaled = baseValue.toLong() + proportionalIncrease + flatIncrease
        require(scaled <= Int.MAX_VALUE.toLong()) {
            "Scaled stat overflow for base=$baseValue at level=$level"
        }
        return scaled.toInt()
    }
}
