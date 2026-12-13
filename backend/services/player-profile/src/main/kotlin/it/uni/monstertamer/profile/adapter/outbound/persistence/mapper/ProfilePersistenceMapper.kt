package it.uni.monstertamer.profile.adapter.outbound.persistence.mapper

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.AvatarJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.FactionJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.FriendshipJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.GameInitializationJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.PlayerProfileJpaEntity
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.DisplayName
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.PlayerTimezone
import it.uni.monstertamer.profile.domain.model.RequestedProfilePatch
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@JsonIgnoreProperties(ignoreUnknown = true)
data class PersistedRequestedProfileDto(
    val displayName: String? = null,
    val avatarId: String? = null,
    val factionId: String? = null,
    val timezone: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PersistedStarterSnapshotDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
)

@ApplicationScoped
class ProfilePersistenceMapper(
    private val objectMapper: ObjectMapper,
) {
    fun toDomain(entity: AvatarJpaEntity): AvatarOption = AvatarOption(
        id = entity.id,
        code = entity.code,
        name = entity.name,
        imageKey = entity.imageKey,
        active = entity.active,
        sortOrder = entity.sortOrder,
    )

    fun toDomain(entity: FactionJpaEntity): FactionOption = FactionOption(
        id = entity.id,
        code = entity.code,
        name = entity.name,
        description = entity.description,
        affinityElement = entity.affinityElement,
        active = entity.active,
        sortOrder = entity.sortOrder,
    )

    fun toDomain(entity: PlayerProfileJpaEntity): PlayerProfile = PlayerProfile(
        playerId = entity.playerId,
        displayName = entity.displayName?.let(DisplayName::reconstitute),
        avatarId = entity.avatarId,
        factionId = entity.factionId,
        timezone = PlayerTimezone.parse(entity.timezone, "timezone"),
        initialized = entity.initialized,
        initializedAt = entity.initializedAt,
        version = entity.version,
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt,
    )

    fun copyToEntity(domain: PlayerProfile, entity: PlayerProfileJpaEntity): PlayerProfileJpaEntity {
        entity.playerId = domain.playerId
        entity.displayName = domain.displayName?.value
        entity.normalizedDisplayName = domain.displayName?.normalized
        entity.avatarId = domain.avatarId
        entity.factionId = domain.factionId
        entity.timezone = domain.timezone.zoneId
        entity.initialized = domain.initialized
        entity.initializedAt = domain.initializedAt
        entity.version = domain.version
        entity.createdAt = domain.createdAt
        entity.updatedAt = domain.updatedAt
        return entity
    }

    fun toDomain(entity: GameInitializationJpaEntity): GameInitialization {
        val starterSpeciesIds = objectMapper
            .readValue(entity.starterSpeciesIdsJson, STRING_LIST_TYPE)
            .map(UUID::fromString)
        val grantedStarters = entity.starterResultJson?.let { raw ->
            objectMapper.readValue(raw, STARTER_LIST_TYPE).map { dto ->
                GrantedStarterSnapshot(
                    ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
                    speciesId = UUID.fromString(dto.speciesId),
                    speciesCode = dto.speciesCode,
                    speciesName = dto.speciesName,
                    elementType = dto.elementType,
                    level = dto.level,
                    currentHp = dto.currentHp,
                    maxHp = dto.maxHp,
                )
            }
        }.orEmpty()
        val requestedProfile = entity.requestedProfileJson?.let { raw ->
            val dto = objectMapper.readValue(raw, PersistedRequestedProfileDto::class.java)
            RequestedProfilePatch(
                displayName = dto.displayName?.let(DisplayName::reconstitute),
                avatarId = dto.avatarId?.let(UUID::fromString),
                factionId = dto.factionId?.let(UUID::fromString),
                timezone = dto.timezone?.let { PlayerTimezone.parse(it, "timezone") },
            ).takeIf(RequestedProfilePatch::hasUpdates)
        }
        return GameInitialization(
            id = entity.id,
            playerId = entity.playerId,
            idempotencyKey = entity.idempotencyKey,
            requestFingerprint = entity.requestFingerprint,
            starterSpeciesIds = starterSpeciesIds,
            requestedProfile = requestedProfile,
            status = entity.status,
            starterOperationId = entity.starterOperationId,
            grantedStarters = grantedStarters,
            walletOperationId = entity.walletOperationId,
            walletBalanceCoins = entity.walletBalanceCoins,
            attemptCount = entity.attemptCount,
            leaseToken = entity.leaseToken,
            leaseUntil = entity.leaseUntil,
            nextAttemptAt = entity.nextAttemptAt,
            failureCode = entity.failureCode,
            failureReason = entity.failureReason,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
            completedAt = entity.completedAt,
        )
    }

    fun copyToEntity(
        domain: GameInitialization,
        entity: GameInitializationJpaEntity,
    ): GameInitializationJpaEntity {
        entity.id = domain.id
        entity.playerId = domain.playerId
        entity.idempotencyKey = domain.idempotencyKey
        entity.requestFingerprint = domain.requestFingerprint
        entity.starterSpeciesIdsJson = objectMapper.writeValueAsString(domain.starterSpeciesIds.map(UUID::toString))
        entity.requestedProfileJson = domain.requestedProfile
            ?.takeIf(RequestedProfilePatch::hasUpdates)
            ?.let { patch ->
                objectMapper.writeValueAsString(
                    PersistedRequestedProfileDto(
                        displayName = patch.displayName?.value,
                        avatarId = patch.avatarId?.toString(),
                        factionId = patch.factionId?.toString(),
                        timezone = patch.timezone?.zoneId,
                    ),
                )
            }
        entity.status = domain.status
        entity.starterOperationId = domain.starterOperationId
        entity.starterResultJson = if (domain.grantedStarters.isEmpty()) {
            null
        } else {
            objectMapper.writeValueAsString(
                domain.grantedStarters.map { starter ->
                    PersistedStarterSnapshotDto(
                        ownedMonsterId = starter.ownedMonsterId.toString(),
                        speciesId = starter.speciesId.toString(),
                        speciesCode = starter.speciesCode,
                        speciesName = starter.speciesName,
                        elementType = starter.elementType,
                        level = starter.level,
                        currentHp = starter.currentHp,
                        maxHp = starter.maxHp,
                    )
                },
            )
        }
        entity.walletOperationId = domain.walletOperationId
        entity.walletBalanceCoins = domain.walletBalanceCoins
        entity.attemptCount = domain.attemptCount
        entity.leaseToken = domain.leaseToken
        entity.leaseUntil = domain.leaseUntil
        entity.nextAttemptAt = domain.nextAttemptAt
        entity.failureCode = domain.failureCode
        entity.failureReason = domain.failureReason
        entity.createdAt = domain.createdAt
        entity.updatedAt = domain.updatedAt
        entity.completedAt = domain.completedAt
        return entity
    }

    fun toDomain(entity: FriendshipJpaEntity): Friendship = Friendship(
        id = entity.id,
        pair = CanonicalPlayerPair.of(entity.playerLowId, entity.playerHighId),
        requesterId = entity.requesterId,
        addresseeId = entity.addresseeId,
        status = entity.status,
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt,
        acceptedAt = entity.acceptedAt,
    )

    fun copyToEntity(domain: Friendship, entity: FriendshipJpaEntity): FriendshipJpaEntity {
        entity.id = domain.id
        entity.playerLowId = domain.pair.lowId
        entity.playerHighId = domain.pair.highId
        entity.requesterId = domain.requesterId
        entity.addresseeId = domain.addresseeId
        entity.status = domain.status
        entity.createdAt = domain.createdAt
        entity.updatedAt = domain.updatedAt
        entity.acceptedAt = domain.acceptedAt
        return entity
    }

    companion object {
        private val STRING_LIST_TYPE = object : TypeReference<List<String>>() {}
        private val STARTER_LIST_TYPE = object : TypeReference<List<PersistedStarterSnapshotDto>>() {}
    }
}
