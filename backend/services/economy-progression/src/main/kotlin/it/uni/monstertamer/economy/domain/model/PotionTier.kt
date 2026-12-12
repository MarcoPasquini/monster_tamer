package it.uni.monstertamer.economy.domain.model

enum class PotionTier {
    BASE,
    PRO,
    ULTRA,
}

data class PotionRule(
    val tier: PotionTier,
    val priceCoins: Long,
    val healAmountHp: Int,
    val version: String,
) {
    init {
        require(priceCoins > 0) { "Potion price must be positive" }
        require(healAmountHp > 0) { "Potion healing amount must be positive" }
        require(version.isNotBlank()) { "Potion rule version must not be blank" }
    }
}

class PotionCatalog(
    rules: List<PotionRule>,
) {
    private val rulesByTier = rules.associateBy(PotionRule::tier)

    init {
        require(rules.size == PotionTier.entries.size) { "Exactly one rule is required per potion tier" }
        require(rulesByTier.size == PotionTier.entries.size) { "Duplicate potion tier rules are not allowed" }
        require(rulesByTier.keys == PotionTier.entries.toSet()) { "A rule is required for every potion tier" }
    }

    fun ruleFor(tier: PotionTier): PotionRule = rulesByTier.getValue(tier)

    fun allRules(): List<PotionRule> = PotionTier.entries.map(::ruleFor)
}
