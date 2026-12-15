package it.uni.monstertamer.profile.application.query

import java.util.UUID

data class GetMyProfileQuery(
    val playerId: UUID,
    val username: String? = null,
)

data class GetInitializationStatusQuery(
    val playerId: UUID,
)

data class SearchPlayersQuery(
    val authenticatedPlayerId: UUID,
    val rawQuery: String?,
    val limit: Int?,
)

data class ListFriendsQuery(
    val playerId: UUID,
)

data class GetFriendshipQuery(
    val authenticatedPlayerId: UUID,
    val friendshipId: UUID,
)
