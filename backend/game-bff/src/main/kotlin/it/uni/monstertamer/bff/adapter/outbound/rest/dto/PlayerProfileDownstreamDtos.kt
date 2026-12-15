package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamAvatarDto(
    val id: String,
    val code: String,
    val name: String,
    val imageKey: String,
    val imageUrl: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamPlayerProfileDto(
    val playerId: String,
    val username: String? = null,
    val displayName: String? = null,
    val avatar: DownstreamAvatarDto? = null,
    val timezone: String,
    val initialized: Boolean,
    val initializationStatus: String,
    val initializedAt: Instant? = null,
    val version: Long,
    val createdAt: Instant? = null,
    val updatedAt: Instant? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamPublicPlayerSummaryDto(
    val playerId: String,
    val username: String? = null,
    val displayName: String? = null,
    val avatar: DownstreamAvatarDto? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamFriendshipItemDto(
    val friendshipId: String,
    val status: String,
    val requesterId: String,
    val addresseeId: String,
    val otherPlayer: DownstreamPublicPlayerSummaryDto,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acceptedAt: Instant? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamFriendsOverviewDto(
    val friends: List<DownstreamFriendshipItemDto> = emptyList(),
    val receivedRequests: List<DownstreamFriendshipItemDto> = emptyList(),
    val sentRequests: List<DownstreamFriendshipItemDto> = emptyList(),
)
