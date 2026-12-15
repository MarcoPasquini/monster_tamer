package it.uni.monstertamer.profile.adapter.inbound.rest.mapper

import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarOptionResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarsListResponse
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
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import java.util.UUID

object ProfileRestMapper {
    fun toUpdateCommand(
        playerId: UUID,
        username: String?,
        request: UpdateMyProfileRequest?,
    ): UpdateMyProfileCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        return UpdateMyProfileCommand(
            playerId = playerId,
            username = username,
            displayName = body.displayNamePatch(),
            avatarId = body.avatarIdPatch(),
            timezone = body.timezonePatch(),
            expectedVersion = body.expectedVersion,
        )
    }

    fun toInitializeCommand(
        playerId: UUID,
        username: String?,
        idempotencyKey: String?,
        request: InitializeGameRequest?,
    ): InitializeGameCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        val rawSpecies = body.starterSpeciesIds
            ?: throw DomainValidationException("starterSpeciesIds is required", "starterSpeciesIds")
        val speciesIds = rawSpecies.map { raw -> parseRequiredUuid(raw, "starterSpeciesIds") }
        val avatarId = body.avatarId?.let { parseRequiredUuid(it, "avatarId") }
        return InitializeGameCommand(
            playerId = playerId,
            username = username,
            idempotencyKey = idempotencyKey,
            starterSpeciesIds = speciesIds,
            displayName = body.displayName,
            avatarId = avatarId,
            timezone = body.timezone,
        )
    }

    fun toSendFriendRequestCommand(
        requesterId: UUID,
        requesterUsername: String?,
        request: SendFriendRequestDto?,
    ): SendFriendRequestCommand {
        val body = request ?: throw DomainValidationException("Request body is required")
        val targetId = parseRequiredUuid(body.targetPlayerId, "targetPlayerId")
        return SendFriendRequestCommand(
            requesterId = requesterId,
            requesterUsername = requesterUsername,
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

    fun resolveAssetUrl(assetsBaseUrl: String, assetKey: String): String {
        val normalizedBase = assetsBaseUrl.trim().trimEnd('/')
        val normalizedKey = assetKey.trim().trimStart('/')
        return "$normalizedBase/$normalizedKey"
    }

    fun toAvatarsResponse(avatars: List<AvatarOption>, assetsBaseUrl: String): AvatarsListResponse =
        AvatarsListResponse(avatars.map { toResponse(it, assetsBaseUrl) })

    fun toResponse(avatar: AvatarOption, assetsBaseUrl: String): AvatarOptionResponse = AvatarOptionResponse(
        id = avatar.id.toString(),
        code = avatar.code,
        name = avatar.name,
        imageKey = avatar.imageKey,
        imageUrl = resolveAssetUrl(assetsBaseUrl, avatar.imageKey),
    )

    fun toResponse(result: PlayerProfileResult, assetsBaseUrl: String): PlayerProfileResponse = PlayerProfileResponse(
        playerId = result.playerId.toString(),
        username = result.username,
        displayName = result.displayName,
        avatar = result.avatar?.let { toResponse(it, assetsBaseUrl) },
        timezone = result.timezone,
        initialized = result.initialized,
        initializationStatus = result.initializationStatus,
        initializedAt = result.initializedAt,
        version = result.version,
        createdAt = result.createdAt,
        updatedAt = result.updatedAt,
    )

    fun toResponse(summary: PublicPlayerSummary, assetsBaseUrl: String): PublicPlayerSummaryResponse =
        PublicPlayerSummaryResponse(
            playerId = summary.playerId.toString(),
            username = summary.username,
            displayName = summary.displayName,
            avatar = summary.avatar?.let { toResponse(it, assetsBaseUrl) },
        )

    fun toResponse(result: PlayerSearchResult, assetsBaseUrl: String): PlayerSearchResponse = PlayerSearchResponse(
        query = result.query,
        players = result.players.map { item ->
            PlayerSearchItemResponse(
                player = toResponse(item.player, assetsBaseUrl),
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

    fun toResponse(result: InitializeGameResult, assetsBaseUrl: String): InitializeGameResponse =
        InitializeGameResponse(
            operationId = result.operationId.toString(),
            status = result.status.name,
            replayed = result.replayed,
            profile = toResponse(result.profile, assetsBaseUrl),
            starterOperationId = result.starterOperationId.toString(),
            grantedStarters = result.grantedStarters.map(::toResponse),
            walletOperationId = result.walletOperationId?.toString(),
            walletBalanceCoins = result.walletBalanceCoins,
            completedAt = result.completedAt,
        )

    fun toResponse(result: FriendshipItemResult, assetsBaseUrl: String): FriendshipItemResponse =
        FriendshipItemResponse(
            friendshipId = result.friendshipId.toString(),
            status = result.status.name,
            requesterId = result.requesterId.toString(),
            addresseeId = result.addresseeId.toString(),
            otherPlayer = toResponse(result.otherPlayer, assetsBaseUrl),
            createdAt = result.createdAt,
            updatedAt = result.updatedAt,
            acceptedAt = result.acceptedAt,
        )

    fun toResponse(result: FriendsOverviewResult, assetsBaseUrl: String): FriendsOverviewResponse =
        FriendsOverviewResponse(
            friends = result.friends.map { toResponse(it, assetsBaseUrl) },
            receivedRequests = result.receivedRequests.map { toResponse(it, assetsBaseUrl) },
            sentRequests = result.sentRequests.map { toResponse(it, assetsBaseUrl) },
        )
}
