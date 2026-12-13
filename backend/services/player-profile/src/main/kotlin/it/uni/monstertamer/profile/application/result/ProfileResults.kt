package it.uni.monstertamer.profile.application.result

import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.FriendshipStatus
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import it.uni.monstertamer.profile.domain.model.InitializationStatus
import it.uni.monstertamer.profile.domain.model.RelationshipState
import java.time.Instant
import java.util.UUID

data class PlayerProfileResult(
    val playerId: UUID,
    val displayName: String?,
    val avatar: AvatarOption?,
    val faction: FactionOption?,
    val timezone: String,
    val initialized: Boolean,
    val initializationStatus: String,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

data class PublicPlayerSummary(
    val playerId: UUID,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarOption?,
    val faction: FactionOption?,
)

data class PlayerSearchItemResult(
    val player: PublicPlayerSummary,
    val relationshipStatus: RelationshipState,
    val friendshipId: UUID?,
)

data class PlayerSearchResult(
    val query: String,
    val players: List<PlayerSearchItemResult>,
    val totalCount: Long,
)

data class InitializationStatusResult(
    val operationId: UUID?,
    val playerId: UUID,
    val status: String,
    val initialized: Boolean,
    val starterSpeciesIds: List<UUID>,
    val starterOperationId: UUID?,
    val grantedStarters: List<GrantedStarterSnapshot>,
    val walletOperationId: UUID?,
    val walletBalanceCoins: Long?,
    val attemptCount: Int,
    val failureCode: String?,
    val failureReason: String?,
    val createdAt: Instant?,
    val updatedAt: Instant?,
    val completedAt: Instant?,
)

data class InitializeGameResult(
    val operationId: UUID,
    val status: InitializationStatus,
    val replayed: Boolean,
    val profile: PlayerProfileResult,
    val starterOperationId: UUID,
    val grantedStarters: List<GrantedStarterSnapshot>,
    val walletOperationId: UUID?,
    val walletBalanceCoins: Long,
    val completedAt: Instant,
)

data class FriendshipItemResult(
    val friendshipId: UUID,
    val status: FriendshipStatus,
    val requesterId: UUID,
    val addresseeId: UUID,
    val otherPlayer: PublicPlayerSummary,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acceptedAt: Instant?,
)

data class FriendsOverviewResult(
    val friends: List<FriendshipItemResult>,
    val receivedRequests: List<FriendshipItemResult>,
    val sentRequests: List<FriendshipItemResult>,
)
