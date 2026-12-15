package it.uni.monstertamer.bff.adapter.outbound.rest

import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamAbilitySnapshotDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamAvatarDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamCatalogAbilityDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamMonsterAbilityDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamOwnedMonsterDto
import it.uni.monstertamer.bff.application.result.AvatarViewResult
import it.uni.monstertamer.bff.application.result.MonsterAbilityResult
import it.uni.monstertamer.bff.application.result.OwnedMonsterSnapshot
import java.util.UUID

internal object DownstreamMappingSupport {
    fun toAvatar(dto: DownstreamAvatarDto): AvatarViewResult = AvatarViewResult(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        imageKey = dto.imageKey,
        imageUrl = dto.imageUrl,
    )

    fun toCatalogAbility(dto: DownstreamCatalogAbilityDto): MonsterAbilityResult = MonsterAbilityResult(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        type = dto.type,
        power = dto.power,
        accuracy = dto.accuracy,
        description = dto.description,
    )

    fun toCollectionAbility(dto: DownstreamMonsterAbilityDto): MonsterAbilityResult = MonsterAbilityResult(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        type = dto.type,
        power = dto.power,
        accuracy = dto.accuracy,
        description = dto.description,
    )

    fun toEncounterAbility(dto: DownstreamAbilitySnapshotDto): MonsterAbilityResult = MonsterAbilityResult(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        type = dto.type,
        power = dto.power,
        accuracy = dto.accuracy,
        description = dto.description,
    )

    fun toOwnedMonster(dto: DownstreamOwnedMonsterDto): OwnedMonsterSnapshot = OwnedMonsterSnapshot(
        id = UUID.fromString(dto.id),
        playerId = UUID.fromString(dto.playerId),
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = dto.elementType,
        imageUrl = dto.imageUrl,
        level = dto.level,
        currentHp = dto.currentHp,
        maxHp = dto.maxHp,
        attack = dto.attack,
        speed = dto.speed,
        status = dto.status,
        inTeam = dto.inTeam,
        teamSlotPosition = dto.teamSlotPosition,
        abilities = dto.abilities.map(::toCollectionAbility),
        acquiredAt = dto.acquiredAt,
        updatedAt = dto.updatedAt,
    )
}
