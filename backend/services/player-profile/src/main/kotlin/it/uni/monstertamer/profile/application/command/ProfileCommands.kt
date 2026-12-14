package it.uni.monstertamer.profile.application.command

import it.uni.monstertamer.profile.domain.model.PatchValue
import java.util.UUID

data class UpdateMyProfileCommand(
    val playerId: UUID,
    val username: String? = null,
    val displayName: PatchValue<String?> = PatchValue.Absent,
    val avatarId: PatchValue<String?> = PatchValue.Absent,
    val timezone: PatchValue<String?> = PatchValue.Absent,
    val expectedVersion: Long? = null,
)

data class InitializeGameCommand(
    val playerId: UUID,
    val username: String? = null,
    val idempotencyKey: String?,
    val starterSpeciesIds: List<UUID>,
    val displayName: String? = null,
    val avatarId: UUID? = null,
    val timezone: String? = null,
)

data class SendFriendRequestCommand(
    val requesterId: UUID,
    val requesterUsername: String? = null,
    val targetPlayerId: UUID,
)

data class AcceptFriendRequestCommand(
    val actingPlayerId: UUID,
    val actingUsername: String? = null,
    val friendshipId: UUID,
)

data class DeclineFriendRequestCommand(
    val actingPlayerId: UUID,
    val friendshipId: UUID,
)

data class CancelFriendRequestCommand(
    val actingPlayerId: UUID,
    val friendshipId: UUID,
)

data class RemoveFriendCommand(
    val actingPlayerId: UUID,
    val friendPlayerId: UUID,
)
