package it.uni.monstertamer.profile.adapter.inbound.rest.dto

import it.uni.monstertamer.profile.domain.model.PatchValue
import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant

// Request DTOs

class UpdateMyProfileRequest {
    private var displayNamePresent = false
    private var avatarIdPresent = false
    private var factionIdPresent = false
    private var timezonePresent = false

    @field:Schema(
        description = "Updated player display name (3-32 characters). Omit to leave unchanged; explicit null is rejected with 400.",
        nullable = false,
        minLength = 3,
        maxLength = 32,
    )
    var displayName: String? = null
        set(value) {
            field = value
            displayNamePresent = true
        }

    @field:Schema(
        description = "Selected avatar UUID. Omit to leave unchanged; explicit null clears the avatar.",
        format = "uuid",
        nullable = true,
    )
    var avatarId: String? = null
        set(value) {
            field = value
            avatarIdPresent = true
        }

    @field:Schema(
        description = "Selected faction UUID (one-time selection per US-08). Omit to leave unchanged; explicit null is rejected.",
        format = "uuid",
        nullable = false,
    )
    var factionId: String? = null
        set(value) {
            field = value
            factionIdPresent = true
        }

    @field:Schema(
        description = "Valid IANA timezone identifier (e.g. UTC, Europe/Rome). Omit to leave unchanged; explicit null is rejected with 400.",
        nullable = false,
    )
    var timezone: String? = null
        set(value) {
            field = value
            timezonePresent = true
        }

    @field:Schema(
        description = "Optional optimistic concurrency version obtained from GET /api/v1/players/me.",
        minimum = "0",
    )
    var expectedVersion: Long? = null

    fun displayNamePatch(): PatchValue<String?> =
        if (displayNamePresent) PatchValue.Present(displayName) else PatchValue.Absent

    fun avatarIdPatch(): PatchValue<String?> =
        if (avatarIdPresent) PatchValue.Present(avatarId) else PatchValue.Absent

    fun factionIdPatch(): PatchValue<String?> =
        if (factionIdPresent) PatchValue.Present(factionId) else PatchValue.Absent

    fun timezonePatch(): PatchValue<String?> =
        if (timezonePresent) PatchValue.Present(timezone) else PatchValue.Absent
}

class InitializeGameRequest {
    @field:Schema(
        description = "Selected starter species UUID(s) from Monster Catalog.",
        required = true,
    )
    var starterSpeciesIds: List<String>? = null

    @field:Schema(
        description = "Optional initial display name (3-32 characters).",
        minLength = 3,
        maxLength = 32,
    )
    var displayName: String? = null

    @field:Schema(
        description = "Optional initial avatar UUID.",
        format = "uuid",
    )
    var avatarId: String? = null

    @field:Schema(
        description = "Optional initial faction UUID.",
        format = "uuid",
    )
    var factionId: String? = null

    @field:Schema(
        description = "Optional IANA timezone preference (defaults to UTC).",
    )
    var timezone: String? = null
}

class SendFriendRequestDto {
    @field:Schema(
        description = "Target player UUID to invite as a friend.",
        format = "uuid",
        required = true,
    )
    var targetPlayerId: String? = null
}

// Response DTOs

data class AvatarOptionResponse(
    val id: String,
    val code: String,
    val name: String,
    val imageKey: String,
)

data class AvatarsListResponse(
    val avatars: List<AvatarOptionResponse>,
)

data class FactionOptionResponse(
    val id: String,
    val code: String,
    val name: String,
    val description: String,
    val affinityElement: String,
)

data class FactionsListResponse(
    val factions: List<FactionOptionResponse>,
)

data class PlayerProfileResponse(
    val playerId: String,
    val displayName: String?,
    val avatar: AvatarOptionResponse?,
    val faction: FactionOptionResponse?,
    val timezone: String,
    val initialized: Boolean,
    val initializationStatus: String,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

data class PublicPlayerSummaryResponse(
    val playerId: String,
    val displayName: String?,
    val avatar: AvatarOptionResponse?,
    val faction: FactionOptionResponse?,
)

data class PlayerSearchItemResponse(
    val player: PublicPlayerSummaryResponse,
    val relationshipStatus: String,
    val friendshipId: String?,
)

data class PlayerSearchResponse(
    val query: String,
    val players: List<PlayerSearchItemResponse>,
    val totalCount: Int,
)

data class GrantedStarterResponse(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
)

data class InitializationStatusResponse(
    val operationId: String?,
    val playerId: String,
    val status: String,
    val initialized: Boolean,
    val starterSpeciesIds: List<String>,
    val starterOperationId: String?,
    val grantedStarters: List<GrantedStarterResponse>,
    val walletBalanceCoins: Long?,
    val attemptCount: Int,
    val failureCode: String?,
    val failureReason: String?,
    val createdAt: Instant?,
    val updatedAt: Instant?,
    val completedAt: Instant?,
)

data class InitializeGameResponse(
    val operationId: String,
    val status: String,
    val replayed: Boolean,
    val profile: PlayerProfileResponse,
    val starterOperationId: String,
    val grantedStarters: List<GrantedStarterResponse>,
    val walletBalanceCoins: Long,
    val completedAt: Instant,
)

data class FriendshipItemResponse(
    val friendshipId: String,
    val status: String,
    val requesterId: String,
    val addresseeId: String,
    val otherPlayer: PublicPlayerSummaryResponse,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acceptedAt: Instant?,
)

data class FriendsOverviewResponse(
    val friends: List<FriendshipItemResponse>,
    val receivedRequests: List<FriendshipItemResponse>,
    val sentRequests: List<FriendshipItemResponse>,
)
