package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamMonsterAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamOwnedMonsterDto(
    val id: String,
    val playerId: String,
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
    val inTeam: Boolean,
    val teamSlotPosition: Int? = null,
    val abilities: List<DownstreamMonsterAbilityDto> = emptyList(),
    val acquiredAt: Instant,
    val updatedAt: Instant,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamRosterDto(
    val monsters: List<DownstreamOwnedMonsterDto> = emptyList(),
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamTeamSlotDto(
    val slotPosition: Int,
    val monster: DownstreamOwnedMonsterDto,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamTeamDto(
    val teamId: String? = null,
    val playerId: String,
    val version: Long,
    val valid: Boolean,
    val validationErrors: List<String> = emptyList(),
    val slots: List<DownstreamTeamSlotDto> = emptyList(),
    val updatedAt: Instant? = null,
)
