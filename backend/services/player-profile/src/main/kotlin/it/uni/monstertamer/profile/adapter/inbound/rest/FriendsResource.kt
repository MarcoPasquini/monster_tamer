package it.uni.monstertamer.profile.adapter.inbound.rest

import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FriendsOverviewResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FriendshipItemResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.SendFriendRequestDto
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.profile.adapter.inbound.rest.mapper.ProfileRestMapper
import it.uni.monstertamer.profile.application.command.AcceptFriendRequestCommand
import it.uni.monstertamer.profile.application.command.CancelFriendRequestCommand
import it.uni.monstertamer.profile.application.command.DeclineFriendRequestCommand
import it.uni.monstertamer.profile.application.command.RemoveFriendCommand
import it.uni.monstertamer.profile.application.query.GetFriendshipQuery
import it.uni.monstertamer.profile.application.query.ListFriendsQuery
import it.uni.monstertamer.profile.application.usecase.AcceptFriendRequestUseCase
import it.uni.monstertamer.profile.application.usecase.CancelFriendRequestUseCase
import it.uni.monstertamer.profile.application.usecase.DeclineFriendRequestUseCase
import it.uni.monstertamer.profile.application.usecase.GetFriendshipUseCase
import it.uni.monstertamer.profile.application.usecase.ListFriendsUseCase
import it.uni.monstertamer.profile.application.usecase.RemoveFriendUseCase
import it.uni.monstertamer.profile.application.usecase.SendFriendRequestUseCase
import it.uni.monstertamer.profile.config.ProfileAssetsConfiguration
import it.uni.monstertamer.serviceauth.AuthenticatedPlayerResolver
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.DELETE
import jakarta.ws.rs.GET
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import org.jboss.resteasy.reactive.ResponseStatus
import org.jboss.resteasy.reactive.RestResponse

@Path("/api/v1/friends")
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Friends", description = "Friend requests and active friend list management (US-33, US-34)")
@SecurityRequirement(name = "bearerAuth")
class FriendsResource(
    private val playerResolver: AuthenticatedPlayerResolver,
    private val listFriends: ListFriendsUseCase,
    private val getFriendship: GetFriendshipUseCase,
    private val sendFriendRequest: SendFriendRequestUseCase,
    private val acceptFriendRequest: AcceptFriendRequestUseCase,
    private val declineFriendRequest: DeclineFriendRequestUseCase,
    private val cancelFriendRequest: CancelFriendRequestUseCase,
    private val removeFriend: RemoveFriendUseCase,
    private val assetsConfig: ProfileAssetsConfiguration,
) {
    @GET
    @Operation(
        summary = "List friends and pending friend requests",
        description = "Returns the authenticated player's active friends, received pending requests, and sent pending requests separately, excluding unrelated relationships (US-34 Cases 1 & 3).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Friends overview for the authenticated player",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = FriendsOverviewResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getFriends(): FriendsOverviewResponse = ProfileRestMapper.toResponse(
        listFriends.execute(ListFriendsQuery(playerResolver.requirePlayerId())),
        assetsConfig.baseUrl(),
    )

    @POST
    @Path("/requests")
    @ResponseStatus(201)
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Send a friend request",
        description = "Creates a pending friend request from the authenticated player to an initialized player (initialized=true) (US-33 Cases 2 & 3). Uninitialized or unknown target players return 404 PLAYER_NOT_FOUND.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "201",
                description = "Friend request created in PENDING status",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = FriendshipItemResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed request or invalid targetPlayerId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:write scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Target player does not exist or has not completed initialization (PLAYER_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Players are already friends (ALREADY_FRIENDS) or a pending request already exists (FRIEND_REQUEST_ALREADY_EXISTS)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Sender has not completed game initialization (PLAYER_NOT_INITIALIZED) or attempted to friend themselves (CANNOT_FRIEND_SELF)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun sendRequest(request: SendFriendRequestDto?): RestResponse<FriendshipItemResponse> {
        val player = playerResolver.requirePlayer()
        val result = sendFriendRequest.execute(
            ProfileRestMapper.toSendFriendRequestCommand(player.playerId, player.username, request),
        )
        return RestResponse.status(
            RestResponse.Status.CREATED,
            ProfileRestMapper.toResponse(result, assetsConfig.baseUrl()),
        )
    }

    @GET
    @Path("/requests/{friendshipId}")
    @Operation(
        summary = "Inspect a friend request or friendship",
        description = "Returns details only if the authenticated player is one of the two participants; rejects unrelated callers with 403 OWNERSHIP_VIOLATION (US-33 Case 6, US-34 Case 3).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Friendship or pending request details",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = FriendshipItemResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed friendshipId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Caller is not a participant (OWNERSHIP_VIOLATION) or insufficient scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Friendship not found (FRIENDSHIP_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getRequest(@PathParam("friendshipId") rawFriendshipId: String): FriendshipItemResponse {
        val friendshipId = ProfileRestMapper.parseRequiredUuid(rawFriendshipId, "friendshipId")
        return ProfileRestMapper.toResponse(
            getFriendship.execute(GetFriendshipQuery(playerResolver.requirePlayerId(), friendshipId)),
            assetsConfig.baseUrl(),
        )
    }

    @POST
    @Path("/requests/{friendshipId}/accept")
    @Operation(
        summary = "Accept a received friend request",
        description = "Idempotently transitions a PENDING friend request to ACCEPTED using friendshipId as natural operation key. Only the addressee may accept; repeating the call as the addressee after acceptance returns 200 OK with the existing accepted friendship (US-33 Cases 4 & 6).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Friend request accepted (or already accepted by this recipient)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = FriendshipItemResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed friendshipId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Caller is not the recipient (OWNERSHIP_VIOLATION) or missing game:write scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Friend request not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun acceptRequest(@PathParam("friendshipId") rawFriendshipId: String): FriendshipItemResponse {
        val player = playerResolver.requirePlayer()
        val friendshipId = ProfileRestMapper.parseRequiredUuid(rawFriendshipId, "friendshipId")
        return ProfileRestMapper.toResponse(
            acceptFriendRequest.execute(AcceptFriendRequestCommand(player.playerId, player.username, friendshipId)),
            assetsConfig.baseUrl(),
        )
    }

    @POST
    @Path("/requests/{friendshipId}/decline")
    @ResponseStatus(204)
    @Operation(
        summary = "Decline a received friend request",
        description = "Deletes a PENDING friend request without creating a friendship, allowing future requests. Only the addressee may decline (US-33 Cases 5 & 6).",
    )
    @APIResponses(
        value = [
            APIResponse(responseCode = "204", description = "Friend request declined"),
            APIResponse(
                responseCode = "400",
                description = "Malformed friendshipId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Caller is not the recipient (OWNERSHIP_VIOLATION) or missing game:write scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Friend request not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Relationship is no longer pending (FRIEND_REQUEST_NOT_PENDING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun declineRequest(@PathParam("friendshipId") rawFriendshipId: String): RestResponse<Void> {
        val friendshipId = ProfileRestMapper.parseRequiredUuid(rawFriendshipId, "friendshipId")
        declineFriendRequest.execute(DeclineFriendRequestCommand(playerResolver.requirePlayerId(), friendshipId))
        return RestResponse.noContent()
    }

    @DELETE
    @Path("/requests/{friendshipId}")
    @ResponseStatus(204)
    @Operation(
        summary = "Cancel a sent friend request",
        description = "Deletes a PENDING friend request sent by the authenticated player, allowing future requests. Only the sender may cancel (US-33 Cases 5 & 6).",
    )
    @APIResponses(
        value = [
            APIResponse(responseCode = "204", description = "Friend request cancelled"),
            APIResponse(
                responseCode = "400",
                description = "Malformed friendshipId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Caller is not the sender (OWNERSHIP_VIOLATION) or missing game:write scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Friend request not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Relationship is no longer pending (FRIEND_REQUEST_NOT_PENDING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun cancelRequest(@PathParam("friendshipId") rawFriendshipId: String): RestResponse<Void> {
        val friendshipId = ProfileRestMapper.parseRequiredUuid(rawFriendshipId, "friendshipId")
        cancelFriendRequest.execute(CancelFriendRequestCommand(playerResolver.requirePlayerId(), friendshipId))
        return RestResponse.noContent()
    }

    @DELETE
    @Path("/{friendPlayerId}")
    @ResponseStatus(204)
    @Operation(
        summary = "Remove an active friend",
        description = "Deletes an ACCEPTED friendship between the authenticated player and friendPlayerId for both players (US-34 Cases 2 & 3).",
    )
    @APIResponses(
        value = [
            APIResponse(responseCode = "204", description = "Friend removed"),
            APIResponse(
                responseCode = "400",
                description = "Malformed friendPlayerId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:write scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "No friendship found with that player (FRIENDSHIP_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Relationship is pending, not an active friendship (FRIENDSHIP_NOT_ACTIVE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Player attempted to remove themselves (CANNOT_FRIEND_SELF)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun removeFriend(@PathParam("friendPlayerId") rawFriendPlayerId: String): RestResponse<Void> {
        val friendPlayerId = ProfileRestMapper.parseRequiredUuid(rawFriendPlayerId, "friendPlayerId")
        removeFriend.execute(RemoveFriendCommand(playerResolver.requirePlayerId(), friendPlayerId))
        return RestResponse.noContent()
    }
}
