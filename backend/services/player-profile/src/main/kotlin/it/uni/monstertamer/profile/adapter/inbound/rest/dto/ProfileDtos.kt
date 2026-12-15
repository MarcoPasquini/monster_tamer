package it.uni.monstertamer.profile.adapter.inbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import it.uni.monstertamer.profile.domain.model.PatchValue
import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant

// Request DTOs

class UpdateMyProfileRequest {
    @field:JsonIgnore
    @field:Schema(hidden = true)
    private val presentFields = mutableSetOf<String>()

    @field:Schema(
        description = "Updated player display name (3-32 characters). Omit to leave unchanged; explicit null is rejected with 400.",
        nullable = false,
        minLength = 3,
        maxLength = 32,
    )
    var displayName: String? = null
        set(value) {
            field = value
            presentFields.add(FIELD_DISPLAY_NAME)
        }

    @field:Schema(
        description = "Selected avatar UUID. Omit to leave unchanged; explicit null clears the avatar.",
        format = "uuid",
        nullable = true,
    )
    var avatarId: String? = null
        set(value) {
            field = value
            presentFields.add(FIELD_AVATAR_ID)
        }

    @field:Schema(
        description = "Valid IANA timezone identifier (e.g. UTC, Europe/Rome). Omit to leave unchanged; explicit null is rejected with 400.",
        nullable = false,
    )
    var timezone: String? = null
        set(value) {
            field = value
            presentFields.add(FIELD_TIMEZONE)
        }

    @field:Schema(
        description = "Optional optimistic concurrency version obtained from GET /api/v1/players/me.",
        minimum = "0",
    )
    var expectedVersion: Long? = null

    fun displayNamePatch(): PatchValue<String?> =
        if (FIELD_DISPLAY_NAME in presentFields) PatchValue.Present(displayName) else PatchValue.Absent

    fun avatarIdPatch(): PatchValue<String?> =
        if (FIELD_AVATAR_ID in presentFields) PatchValue.Present(avatarId) else PatchValue.Absent

    fun timezonePatch(): PatchValue<String?> =
        if (FIELD_TIMEZONE in presentFields) PatchValue.Present(timezone) else PatchValue.Absent

    companion object {
        private const val FIELD_DISPLAY_NAME = "displayName"
        private const val FIELD_AVATAR_ID = "avatarId"
        private const val FIELD_TIMEZONE = "timezone"
    }
}

class InitializeGameRequest {
    @field:Schema(
        description = "Selected starter species UUID(s) from Monster Catalog.",
        required = true,
        nullable = false,
        minItems = 1,
    )
    var starterSpeciesIds: List<String>? = null

    @field:Schema(
        description = "Optional initial display name (3-32 characters). Applied atomically only when initialization completes.",
        minLength = 3,
        maxLength = 32,
    )
    var displayName: String? = null

    @field:Schema(
        description = "Optional initial avatar UUID. Applied atomically only when initialization completes.",
        format = "uuid",
    )
    var avatarId: String? = null

    @field:Schema(
        description = "Optional IANA timezone preference (defaults to UTC). Applied atomically only when initialization completes.",
    )
    var timezone: String? = null
}

class SendFriendRequestDto {
    @field:Schema(
        description = "Target player UUID to invite as a friend.",
        format = "uuid",
        required = true,
        nullable = false,
    )
    var targetPlayerId: String? = null
}

// Response DTOs

data class AvatarOptionResponse(
    val id: String,
    val code: String,
    val name: String,
    val imageKey: String,
    val imageUrl: String,
)

data class AvatarsListResponse(
    val avatars: List<AvatarOptionResponse>,
)

data class PlayerProfileResponse(
    val playerId: String,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarOptionResponse?,
    val timezone: String,
    val initialized: Boolean,
    @field:Schema(
        description = "Current initialization workflow state",
        enumeration = ["NOT_STARTED", "PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED", "COMPLETED", "FAILED"],
    )
    val initializationStatus: String,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

data class PublicPlayerSummaryResponse(
    val playerId: String,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarOptionResponse?,
)

data class PlayerSearchItemResponse(
    val player: PublicPlayerSummaryResponse,
    @field:Schema(
        description = "Relationship state with the authenticated caller",
        enumeration = ["NONE", "PENDING_SENT", "PENDING_RECEIVED", "FRIENDS"],
    )
    val relationshipStatus: String,
    val friendshipId: String?,
)

data class PlayerSearchResponse(
    val query: String,
    val players: List<PlayerSearchItemResponse>,
    val totalCount: Long,
)

data class GrantedStarterResponse(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(
        description = "Monster element type",
        enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"],
    )
    val elementType: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
)

data class InitializationStatusResponse(
    val operationId: String?,
    val playerId: String,
    @field:Schema(
        description = "Current initialization workflow state",
        enumeration = ["NOT_STARTED", "PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED", "COMPLETED", "FAILED"],
    )
    val status: String,
    val initialized: Boolean,
    val starterSpeciesIds: List<String>,
    val starterOperationId: String?,
    val grantedStarters: List<GrantedStarterResponse>,
    val walletOperationId: String?,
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
    @field:Schema(
        description = "Completed initialization workflow state",
        enumeration = ["PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED", "COMPLETED", "FAILED"],
    )
    val status: String,
    val replayed: Boolean,
    val profile: PlayerProfileResponse,
    val starterOperationId: String,
    val grantedStarters: List<GrantedStarterResponse>,
    val walletOperationId: String?,
    val walletBalanceCoins: Long,
    val completedAt: Instant,
)

data class FriendshipItemResponse(
    val friendshipId: String,
    @field:Schema(
        description = "Friendship lifecycle state",
        enumeration = ["PENDING", "ACCEPTED"],
    )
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
