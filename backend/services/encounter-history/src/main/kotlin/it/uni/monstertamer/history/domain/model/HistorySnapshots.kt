package it.uni.monstertamer.history.domain.model

import it.uni.monstertamer.history.domain.exception.DomainValidationException
import java.util.UUID

data class AbilitySnapshot(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    init {
        if (code.isBlank()) throw DomainValidationException("Ability code must not be blank", "abilities.code")
        if (name.isBlank()) throw DomainValidationException("Ability name must not be blank", "abilities.name")
        if (power < 1) throw DomainValidationException("Ability power must be >= 1", "abilities.power")
        if (accuracy !in 1..100) {
            throw DomainValidationException("Ability accuracy must be in 1..100", "abilities.accuracy")
        }
    }
}

data class OpponentSnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (speciesCode.isBlank()) {
            throw DomainValidationException("Opponent speciesCode must not be blank", "opponent.speciesCode")
        }
        if (speciesName.isBlank()) {
            throw DomainValidationException("Opponent speciesName must not be blank", "opponent.speciesName")
        }
        if (imageUrl.isBlank()) {
            throw DomainValidationException("Opponent imageUrl must not be blank", "opponent.imageUrl")
        }
        if (level !in MIN_LEVEL..MAX_LEVEL) {
            throw DomainValidationException("Opponent level must be in $MIN_LEVEL..$MAX_LEVEL", "opponent.level")
        }
        if (threshold < 0) {
            throw DomainValidationException("Opponent threshold must be >= 0", "opponent.threshold")
        }
        if (maxHp < 1) throw DomainValidationException("Opponent maxHp must be >= 1", "opponent.maxHp")
        if (attack < 1) throw DomainValidationException("Opponent attack must be >= 1", "opponent.attack")
        if (speed < 1) throw DomainValidationException("Opponent speed must be >= 1", "opponent.speed")
        if (abilities.isEmpty()) {
            throw DomainValidationException("Opponent must have at least one ability", "opponent.abilities")
        }
    }

    companion object {
        const val MIN_LEVEL = 1
        const val MAX_LEVEL = 100
    }
}

data class TeamMemberSnapshot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (slotPosition !in MIN_SLOT..MAX_SLOT) {
            throw DomainValidationException("Team slotPosition must be in $MIN_SLOT..$MAX_SLOT", "team.slotPosition")
        }
        if (speciesCode.isBlank()) {
            throw DomainValidationException("Team member speciesCode must not be blank", "team.speciesCode")
        }
        if (speciesName.isBlank()) {
            throw DomainValidationException("Team member speciesName must not be blank", "team.speciesName")
        }
        if (imageUrl.isBlank()) {
            throw DomainValidationException("Team member imageUrl must not be blank", "team.imageUrl")
        }
        if (level !in OpponentSnapshot.MIN_LEVEL..OpponentSnapshot.MAX_LEVEL) {
            throw DomainValidationException("Team member level must be in 1..100", "team.level")
        }
        if (maxHp < 1) throw DomainValidationException("Team member maxHp must be >= 1", "team.maxHp")
        if (initialHp !in 1..maxHp) {
            throw DomainValidationException("Team member initialHp must be in 1..maxHp", "team.initialHp")
        }
        if (remainingHp !in 0..maxHp) {
            throw DomainValidationException("Team member remainingHp must be in 0..maxHp", "team.remainingHp")
        }
        if (attack < 1) throw DomainValidationException("Team member attack must be >= 1", "team.attack")
        if (speed < 1) throw DomainValidationException("Team member speed must be >= 1", "team.speed")
        if (abilities.isEmpty()) {
            throw DomainValidationException("Team member must have at least one ability", "team.abilities")
        }
    }

    companion object {
        const val MIN_SLOT = 1
        const val MAX_SLOT = 3
    }
}

data class RewardSummary(
    val totalCoins: Long,
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val walletTransactionId: UUID? = null,
) {
    init {
        if (totalCoins < 0L) {
            throw DomainValidationException("totalCoins must be >= 0", "rewards.totalCoins")
        }
        if (baseCoins < 0L) {
            throw DomainValidationException("baseCoins must be >= 0", "rewards.baseCoins")
        }
        if (duplicateBonusCoins < 0L) {
            throw DomainValidationException("duplicateBonusCoins must be >= 0", "rewards.duplicateBonusCoins")
        }
        val expectedTotal = try {
            Math.addExact(baseCoins, duplicateBonusCoins)
        } catch (exception: ArithmeticException) {
            throw DomainValidationException(
                "baseCoins ($baseCoins) + duplicateBonusCoins ($duplicateBonusCoins) overflows 64-bit integer",
                "rewards.totalCoins",
            )
        }
        if (totalCoins != expectedTotal) {
            throw DomainValidationException(
                "totalCoins ($totalCoins) must equal baseCoins ($baseCoins) + duplicateBonusCoins ($duplicateBonusCoins)",
                "rewards.totalCoins",
            )
        }
    }
}

data class SettledMonsterSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: MonsterStatus,
    val previousLevel: Int? = null,
) {
    init {
        if (speciesCode.isBlank()) {
            throw DomainValidationException("Settled monster speciesCode must not be blank", "monster.speciesCode")
        }
        if (speciesName.isBlank()) {
            throw DomainValidationException("Settled monster speciesName must not be blank", "monster.speciesName")
        }
        if (imageUrl.isBlank()) {
            throw DomainValidationException("Settled monster imageUrl must not be blank", "monster.imageUrl")
        }
        if (level !in OpponentSnapshot.MIN_LEVEL..OpponentSnapshot.MAX_LEVEL) {
            throw DomainValidationException("Settled monster level must be in 1..100", "monster.level")
        }
        if (maxHp < 1) throw DomainValidationException("Settled monster maxHp must be >= 1", "monster.maxHp")
        if (currentHp !in 0..maxHp) {
            throw DomainValidationException("Settled monster currentHp must be in 0..maxHp", "monster.currentHp")
        }
        if (attack < 1) throw DomainValidationException("Settled monster attack must be >= 1", "monster.attack")
        if (speed < 1) throw DomainValidationException("Settled monster speed must be >= 1", "monster.speed")
        if (status == MonsterStatus.KNOCKED_DOWN && currentHp != 0) {
            throw DomainValidationException(
                "Knocked-down monster must have currentHp = 0",
                "monster.currentHp",
            )
        }
        if (status == MonsterStatus.AVAILABLE && currentHp <= 0) {
            throw DomainValidationException(
                "Available monster must have currentHp > 0",
                "monster.currentHp",
            )
        }
        if (previousLevel != null && previousLevel !in OpponentSnapshot.MIN_LEVEL until level) {
            throw DomainValidationException(
                "previousLevel ($previousLevel) must be in 1..${level - 1}",
                "monster.previousLevel",
            )
        }
    }
}

data class LostMonsterSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
) {
    init {
        if (speciesCode.isBlank()) {
            throw DomainValidationException("Lost monster speciesCode must not be blank", "lostMonsters.speciesCode")
        }
        if (speciesName.isBlank()) {
            throw DomainValidationException("Lost monster speciesName must not be blank", "lostMonsters.speciesName")
        }
        if (imageUrl.isBlank()) {
            throw DomainValidationException("Lost monster imageUrl must not be blank", "lostMonsters.imageUrl")
        }
        if (level !in OpponentSnapshot.MIN_LEVEL..OpponentSnapshot.MAX_LEVEL) {
            throw DomainValidationException("Lost monster level must be in 1..100", "lostMonsters.level")
        }
    }
}

data class ConsequenceSummary(
    val acquisitionOutcome: AcquisitionOutcome,
    val acquiredMonster: SettledMonsterSnapshot? = null,
    val upgradedMonster: SettledMonsterSnapshot? = null,
    val duplicateSpeciesId: UUID? = null,
    val lostMonsters: List<LostMonsterSnapshot> = emptyList(),
    val knockedDownMonsters: List<SettledMonsterSnapshot> = emptyList(),
) {
    init {
        validateAcquisitionConsistency()
        validateLostAndKnockedDownMonsters()
    }

    private fun validateAcquisitionConsistency() {
        when (acquisitionOutcome) {
            AcquisitionOutcome.NONE -> {
                if (acquiredMonster != null || upgradedMonster != null || duplicateSpeciesId != null) {
                    throw DomainValidationException(
                        "acquisitionOutcome NONE must not include acquiredMonster, upgradedMonster, or duplicateSpeciesId",
                        "consequences.acquisitionOutcome",
                    )
                }
            }
            AcquisitionOutcome.ACQUIRED -> {
                if (acquiredMonster == null || upgradedMonster != null || duplicateSpeciesId != null) {
                    throw DomainValidationException(
                        "acquisitionOutcome ACQUIRED requires acquiredMonster and no upgradedMonster or duplicateSpeciesId",
                        "consequences.acquiredMonster",
                    )
                }
            }
            AcquisitionOutcome.UPGRADED -> {
                if (upgradedMonster == null || acquiredMonster != null || duplicateSpeciesId != null) {
                    throw DomainValidationException(
                        "acquisitionOutcome UPGRADED requires upgradedMonster and no acquiredMonster or duplicateSpeciesId",
                        "consequences.upgradedMonster",
                    )
                }
            }
            AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE -> {
                if (duplicateSpeciesId == null || acquiredMonster != null || upgradedMonster != null) {
                    throw DomainValidationException(
                        "acquisitionOutcome DUPLICATE_BONUS_ELIGIBLE requires duplicateSpeciesId and no acquired or upgraded monster",
                        "consequences.duplicateSpeciesId",
                    )
                }
            }
        }
    }

    private fun validateLostAndKnockedDownMonsters() {
        val lostIds = lostMonsters.map { it.ownedMonsterId }
        if (lostIds.size != lostIds.toSet().size) {
            throw DomainValidationException("lostMonsters must not contain duplicate ownedMonsterId values", "consequences.lostMonsters")
        }
        val knockedDownIds = knockedDownMonsters.map { it.ownedMonsterId }
        if (knockedDownIds.size != knockedDownIds.toSet().size) {
            throw DomainValidationException(
                "knockedDownMonsters must not contain duplicate ownedMonsterId values",
                "consequences.knockedDownMonsters",
            )
        }
        if (lostIds.toSet().intersect(knockedDownIds.toSet()).isNotEmpty()) {
            throw DomainValidationException(
                "A monster cannot be both permanently lost and knocked down in the same encounter",
                "consequences",
            )
        }
        if (knockedDownMonsters.any { it.status != MonsterStatus.KNOCKED_DOWN || it.currentHp != 0 }) {
            throw DomainValidationException(
                "All knockedDownMonsters must have status KNOCKED_DOWN and currentHp = 0",
                "consequences.knockedDownMonsters",
            )
        }
    }
}
