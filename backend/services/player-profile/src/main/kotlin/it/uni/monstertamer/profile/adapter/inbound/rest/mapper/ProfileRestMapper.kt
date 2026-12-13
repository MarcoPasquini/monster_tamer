package it.uni.monstertamer.profile.adapter.inbound.rest.mapper

import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarOptionResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarsListResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FactionOptionResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FactionsListResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FriendsOverviewResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FriendshipItemResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.GrantedStarterResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializationStatusResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameRequest
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerProfileResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerSearchItemResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerSearchResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PublicPlayerSummaryResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.SendFriendRequestDto
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.UpdateMyProfileRequest
import it.uni.monstertamer.profile.application.command.InitializeGameCommand
import it.uni.monstertamer.profile.application.command.SendFriendRequestCommand
import it.uni.monstertamer.profile.application.command.UpdateMyProfileCommand
import it.uni.monstertamer.profile.application.result.FriendsOverviewResult
import it.uni.monstertamer.profile.application.result.FriendshipItemResult
import it.uni.monstertamer.profile.application.result.InitializationStatusResult
import it.uni.monstertamer.profile.application.result.InitializeGameResult
import it.uni.monstertamer.profile.application.result.PlayerProfileResult
import it.uni.monstertamer.profile.application.result.PlayerSearchResult
import it.uni.monstertamer.profile.application.result.PublicPlayerSummary
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import java.util.UUID

object ProfileRestMapper {
    fun toUpdateCommand(playerId: UUID, request: UpdateMyProfileRequest?): UpdateMyProfileCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        return UpdateMyProfileCommand(
            playerId = playerId,
            displayName = body.displayNamePatch(),
            avatarId = body.avatarIdPatch(),
            factionId = body.factionIdPatch(),
            timezone = body.timezonePatch(),
            expectedVersion = body.expectedVersion,
        )
    }

    fun toInitializeCommand(
        playerId: UUID,
        idempotencyKey: String?,
        request: InitializeGameRequest?,
    ): InitializeGameCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        val rawSpecies = body.starterSpeciesIds
            ?: throw DomainValidationException("starterSpeciesIds is required", "starterSpeciesIds")
        val speciesIds = rawSpecies.map { raw -> parseRequiredUuid(raw, "starterSpeciesIds") }
        val avatarId = body.avatarId?.let { parseRequiredUuid(it, "avatarId") }
        val factionId = body.factionId?.let { parseRequiredUuid(it, "factionId") }
        return InitializeGameCommand(
            playerId = playerId,
            idempotencyKey = idempotencyKey,
            starterSpeciesIds = speciesIds,
            displayName = body.displayName,
            avatarId = avatarId,
            factionId = factionId,
            timezone = body.timezone,
        )
    }

    fun toSendFriendRequestCommand(
        requesterId: UUID,
        request: SendFriendRequestDto?,
    ): SendFriendRequestCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        val targetId = parseRequiredUuid(body.targetPlayerId, "targetPlayerId")
        return SendFriendRequestCommand(
            requesterId = requesterId,
            targetPlayerId = targetId,
        )
    }

    fun parseRequiredUuid(raw: String?, field: String): UUID {
        val trimmed = raw?.trim()
        if (trimmed.isNullOrEmpty()) {
            throw DomainValidationException("$field must be a valid UUID", field)
        }
        return try {
            UUID.fromString(trimmed)
        } catch (exception: IllegalArgumentException) {
            throw DomainValidationException("$field must be a valid UUID", field, exception)
        }
    }

    fun toAvatarsResponse(avatars: List<AvatarOption>): AvatarsListResponse =
        AvatarsListResponse(avatars.map(::toResponse))

    fun toFactionsResponse(factions: List<FactionOption>): FactionsListResponse =
        FactionsListResponse(factions.map(::toResponse))

    fun toResponse(avatar: AvatarOption): AvatarOptionResponse = AvatarOptionResponse(
        id = avatar.id.toString(),
        code = avatar.code,
        name = avatar.name,
        imageKey = avatar.imageKey,
    )

    fun toResponse(faction: FactionOption): FactionOptionResponse = FactionOptionResponse(
        id = faction.id.toString(),
        code = faction.code,
        name = faction.name,
        description = faction.description,
        affinityElement = faction.affinityElement.name,
    )

    fun toResponse(result: PlayerProfileResult): PlayerProfileResponse = PlayerProfileResponse(
        playerId = result.playerId.toString(),
        displayName = result.displayName,
        avatar = result.avatar?.let(::toResponse),
        faction = result.faction?.let(::toResponse),
        timezone = result.timezone,
        initialized = result.initialized,
        initializationStatus = result.initializationStatus,
        initializedAt = result.initializedAt,
        version = result.version,
        createdAt = result.createdAt,
        updatedAt = result.updatedAt,
    )

    fun toResponse(summary: PublicPlayerSummary): PublicPlayerSummaryResponse = PublicPlayerSummaryResponse(
        playerId = summary.playerId.toString(),
        username = summary.username,
        displayName = summary.displayName,
        avatar = summary.avatar?.let(::toResponse),
        faction = summary.faction?.let(::toResponse),
    )

    fun toResponse(result: PlayerSearchResult): PlayerSearchResponse = PlayerSearchResponse(
        query = result.query,
        players = result.players.map { item ->
            PlayerSearchItemResponse(
                player = toResponse(item.player),
                relationshipStatus = item.relationshipStatus.name,
                friendshipId = item.friendshipId?.toString(),
            )
        },
        totalCount = result.totalCount,
    )

    fun toResponse(snapshot: GrantedStarterSnapshot): GrantedStarterResponse = GrantedStarterResponse(
        ownedMonsterId = snapshot.ownedMonsterId.toString(),
        speciesId = snapshot.speciesId.toString(),
        speciesCode = snapshot.speciesCode,
        speciesName = snapshot.speciesName,
        elementType = snapshot.elementType,
        level = snapshot.level,
        currentHp = snapshot.currentHp,
        maxHp = snapshot.maxHp,
    )

    fun toResponse(result: InitializationStatusResult): InitializationStatusResponse = InitializationStatusResponse(
        operationId = result.operationId?.toString(),
        playerId = result.playerId.toString(),
        status = result.status,
        initialized = result.initialized,
        starterSpeciesIds = result.starterSpeciesIds.map(UUID::toString),
        starterOperationId = result.starterOperationId?.toString(),
        grantedStarters = result.grantedStarters.map(::toResponse),
        walletOperationId = result.walletOperationId?.toString(),
        walletBalanceCoins = result.walletBalanceCoins,
        attemptCount = result.attemptCount,
        failureCode = result.failureCode,
        failureReason = result.failureReason,
        createdAt = result.createdAt,
        updatedAt = result.updatedAt,
        completedAt = result.completedAt,
    )

    fun toResponse(result: InitializeGameResult): InitializeGameResponse = InitializeGameResponse(
        operationId = result.operationId.toString(),
        status = result.status.name,
        replayed = result.replayed,
        profile = toResponse(result.profile),
        starterOperationId = result.starterOperationId.toString(),
        grantedStarters = result.grantedStarters.map(::toResponse),
        walletOperationId = result.walletOperationId?.toString(),
        walletBalanceCoins = result.walletBalanceCoins,
        completedAt = result.completedAt,
    )

    fun toResponse(result: FriendshipItemResult): FriendshipItemResponse = FriendshipItemResponse(
        friendshipId = result.friendshipId.toString(),
        status = result.status.name,
        requesterId = result.requesterId.toString(),
        addresseeId = result.addresseeId.toString(),
        otherPlayer = toResponse(result.otherPlayer),
        createdAt = result.createdAt,
        updatedAt = result.updatedAt,
        acceptedAt = result.acceptedAt,
    )

    fun toResponse(result: FriendsOverviewResult): FriendsOverviewResponse = FriendsOverviewResponse(
        friends = result.friends.map(::toResponse),
        receivedRequests = result.receivedRequests.map(::toResponse),
        sentRequests = result.sentRequests.map(::toResponse),
    )
}
