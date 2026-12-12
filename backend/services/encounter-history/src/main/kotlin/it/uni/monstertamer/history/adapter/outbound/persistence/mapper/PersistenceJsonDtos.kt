package it.uni.monstertamer.history.adapter.outbound.persistence.mapper

data class StoredAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class StoredOpponentSnapshotDto(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<StoredAbilityDto>,
)

data class StoredTeamMemberSnapshotDto(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<StoredAbilityDto>,
)

data class StoredSettledMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
    val previousLevel: Int? = null,
)

data class StoredLostMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class StoredConsequencesDto(
    val acquisitionOutcome: String,
    val acquiredMonster: StoredSettledMonsterDto? = null,
    val upgradedMonster: StoredSettledMonsterDto? = null,
    val duplicateSpeciesId: String? = null,
    val lostMonsters: List<StoredLostMonsterDto> = emptyList(),
    val knockedDownMonsters: List<StoredSettledMonsterDto> = emptyList(),
)
