package it.uni.monstertamer.economy.domain.model

data class EncounterRewardRule(
    val coinsPerOpponentMaxHp: Long,
    val thresholdIncrementPercent: Int,
    val duplicateBonusPercent: Int,
    val version: String,
) {
    init {
        require(coinsPerOpponentMaxHp > 0) { "Coins per opponent max HP must be positive" }
        require(thresholdIncrementPercent >= 0) { "Threshold reward increment must not be negative" }
        require(duplicateBonusPercent >= 0) { "Duplicate reward bonus must not be negative" }
        require(version.isNotBlank()) { "Reward rule version must not be blank" }
    }
}

data class EncounterReward(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
) {
    val totalCoins: Long
        get() = Math.addExact(baseCoins, duplicateBonusCoins)

    companion object {
        val NONE = EncounterReward(0, 0)
    }
}
