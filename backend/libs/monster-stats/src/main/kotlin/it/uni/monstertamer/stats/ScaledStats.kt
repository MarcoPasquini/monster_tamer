package it.uni.monstertamer.stats

/**
 * Effective combat statistics of a monster instance at a given level.
 */
data class ScaledStats(
    val level: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
) {
    init {
        require(level in MonsterStatScalingPolicy.MIN_LEVEL..MonsterStatScalingPolicy.MAX_LEVEL) {
            "Level must be between ${MonsterStatScalingPolicy.MIN_LEVEL} and " +
                "${MonsterStatScalingPolicy.MAX_LEVEL}, was $level"
        }
        require(maxHp > 0) { "Scaled max HP must be positive, was $maxHp" }
        require(attack > 0) { "Scaled attack must be positive, was $attack" }
        require(speed > 0) { "Scaled speed must be positive, was $speed" }
    }
}
