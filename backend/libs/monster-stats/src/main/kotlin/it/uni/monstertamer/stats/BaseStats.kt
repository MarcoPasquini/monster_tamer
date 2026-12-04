package it.uni.monstertamer.stats

/**
 * Immutable level-1 base statistics of a monster species.
 */
data class BaseStats(
    val hp: Int,
    val attack: Int,
    val speed: Int,
) {
    init {
        require(hp > 0) { "Base HP must be positive, was $hp" }
        require(attack > 0) { "Base attack must be positive, was $attack" }
        require(speed > 0) { "Base speed must be positive, was $speed" }
    }
}
