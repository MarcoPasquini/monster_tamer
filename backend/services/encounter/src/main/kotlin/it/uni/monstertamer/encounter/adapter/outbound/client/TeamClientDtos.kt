package it.uni.monstertamer.encounter.adapter.outbound.client

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamMonsterAbilityClientDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val type: String = "",
    val power: Int = 0,
    val accuracy: Int = 0,
    val description: String = "",
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamOwnedMonsterClientDto(
    val id: String = "",
    val playerId: String = "",
    val speciesId: String = "",
    val speciesCode: String = "",
    val speciesName: String = "",
    val elementType: String = "",
    val imageUrl: String? = null,
    val imagePath: String? = null,
    val level: Int = 1,
    val currentHp: Int = 0,
    val maxHp: Int = 1,
    val attack: Int = 1,
    val speed: Int = 1,
    val status: String = "AVAILABLE",
    val abilities: List<TeamMonsterAbilityClientDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamSlotClientDto(
    val slotPosition: Int = 1,
    val monster: TeamOwnedMonsterClientDto = TeamOwnedMonsterClientDto(),
)

data class ValidateTeamClientRequest(
    val playerId: String,
    val expectedVersion: Long? = null,
    val lastCompletedEncounterId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamProblemClientDto(
    val code: String? = null,
    val title: String? = null,
    val detail: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class CurrentTeamClientDto(
    val teamId: String? = null,
    val playerId: String = "",
    val version: Long = 0L,
    val valid: Boolean = false,
    val validationErrors: List<String> = emptyList(),
    val slots: List<TeamSlotClientDto> = emptyList(),
)
