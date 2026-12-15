package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.PlayerProfileRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamFriendsOverviewDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamPlayerProfileDto
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.PlayerProfileGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.FriendRequestPreviewResult
import it.uni.monstertamer.bff.application.result.FriendsOverviewSnapshot
import it.uni.monstertamer.bff.application.result.PlayerProfileSnapshot
import it.uni.monstertamer.bff.application.result.PublicPlayerSummarySnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestPlayerProfileGateway(
    @RestClient private val client: PlayerProfileRestClient,
    private val errorSupport: UpstreamErrorSupport,
    private val budgetSettings: BffBudgetSettings,
) : PlayerProfileGateway {
    override fun getMyProfile(correlationId: String): Uni<UpstreamResult<PlayerProfileSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.PLAYER_PROFILE,
            operation = "getMyProfile",
            dtoClass = DownstreamPlayerProfileDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                PlayerProfileSnapshot(
                    playerId = UUID.fromString(dto.playerId),
                    username = dto.username,
                    displayName = dto.displayName,
                    avatar = dto.avatar?.let(DownstreamMappingSupport::toAvatar),
                    timezone = dto.timezone,
                    initialized = dto.initialized,
                    initializationStatus = dto.initializationStatus,
                    initializedAt = dto.initializedAt,
                    version = dto.version,
                    createdAt = dto.createdAt,
                    updatedAt = dto.updatedAt,
                )
            },
            supplier = { client.getMyProfile(correlationId) },
        )

    override fun getFriendsOverview(correlationId: String): Uni<UpstreamResult<FriendsOverviewSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.PLAYER_PROFILE,
            operation = "getFriendsOverview",
            dtoClass = DownstreamFriendsOverviewDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                val previewLimit = budgetSettings.friendRequestsPreviewLimit().coerceAtLeast(0)
                FriendsOverviewSnapshot(
                    friendsCount = dto.friends.size,
                    pendingReceivedCount = dto.receivedRequests.size,
                    pendingSentCount = dto.sentRequests.size,
                    pendingReceivedPreview = dto.receivedRequests.take(previewLimit).map { item ->
                        FriendRequestPreviewResult(
                            friendshipId = UUID.fromString(item.friendshipId),
                            requesterId = UUID.fromString(item.requesterId),
                            addresseeId = UUID.fromString(item.addresseeId),
                            otherPlayer = PublicPlayerSummarySnapshot(
                                playerId = UUID.fromString(item.otherPlayer.playerId),
                                username = item.otherPlayer.username,
                                displayName = item.otherPlayer.displayName,
                                avatar = item.otherPlayer.avatar?.let(DownstreamMappingSupport::toAvatar),
                            ),
                            createdAt = item.createdAt,
                        )
                    },
                )
            },
            supplier = { client.getFriendsOverview(correlationId) },
        )
}
