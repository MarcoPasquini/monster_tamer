package it.uni.monstertamer.collection.adapter.outbound.persistence.mapper

import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.CollectionOperationJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.OwnedMonsterJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.TeamJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.TeamSlotId
import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.TeamSlotJpaEntity
import it.uni.monstertamer.collection.domain.model.CollectionOperationRecord
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.model.TeamSlot

object CollectionPersistenceMapper {
    fun toDomain(entity: OwnedMonsterJpaEntity): OwnedMonster = OwnedMonster(
        id = entity.id,
        playerId = entity.playerId,
        speciesId = entity.speciesId,
        level = entity.level,
        currentHp = entity.currentHp,
        status = entity.status,
        knockdownUntil = entity.knockdownUntil,
        acquiredAt = entity.acquiredAt,
        updatedAt = entity.updatedAt,
        version = entity.version,
    )

    fun toNewEntity(domain: OwnedMonster): OwnedMonsterJpaEntity = OwnedMonsterJpaEntity().apply {
        id = domain.id
        playerId = domain.playerId
        speciesId = domain.speciesId
        level = domain.level
        currentHp = domain.currentHp
        status = domain.status
        knockdownUntil = domain.knockdownUntil
        acquiredAt = domain.acquiredAt
        updatedAt = domain.updatedAt
        version = domain.version
    }

    fun applyToEntity(domain: OwnedMonster, entity: OwnedMonsterJpaEntity) {
        entity.level = domain.level
        entity.currentHp = domain.currentHp
        entity.status = domain.status
        entity.knockdownUntil = domain.knockdownUntil
        entity.updatedAt = domain.updatedAt
    }

    fun toDomain(team: TeamJpaEntity, slots: List<TeamSlotJpaEntity>): Team = Team(
        id = team.id,
        playerId = team.playerId,
        version = team.version,
        slots = slots.sortedBy { it.id.slotPosition }.map { slot ->
            TeamSlot(
                slotPosition = slot.id.slotPosition,
                ownedMonsterId = slot.ownedMonsterId,
            )
        },
        createdAt = team.createdAt,
        updatedAt = team.updatedAt,
    )

    fun toSlotEntity(team: Team, slot: TeamSlot): TeamSlotJpaEntity = TeamSlotJpaEntity().apply {
        id = TeamSlotId(teamId = team.id, slotPosition = slot.slotPosition)
        playerId = team.playerId
        ownedMonsterId = slot.ownedMonsterId
    }

    fun toDomain(entity: CollectionOperationJpaEntity): CollectionOperationRecord = CollectionOperationRecord(
        id = entity.id,
        operationType = entity.operationType,
        operationKey = entity.operationKey,
        idempotencyKey = entity.idempotencyKey,
        playerId = entity.playerId,
        requestFingerprint = entity.requestFingerprint,
        responseStatus = entity.responseStatus,
        responsePayload = entity.responsePayload,
        createdAt = entity.createdAt,
    )

    fun toEntity(domain: CollectionOperationRecord): CollectionOperationJpaEntity =
        CollectionOperationJpaEntity().apply {
            id = domain.id
            operationType = domain.operationType
            operationKey = domain.operationKey
            idempotencyKey = domain.idempotencyKey
            playerId = domain.playerId
            requestFingerprint = domain.requestFingerprint
            responseStatus = domain.responseStatus
            responsePayload = domain.responsePayload
            createdAt = domain.createdAt
        }
}
