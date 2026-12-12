package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainOwnershipException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

enum class FriendshipStatus {
    PENDING,
    ACCEPTED,
}

enum class RelationshipState {
    NONE,
    PENDING_SENT,
    PENDING_RECEIVED,
    FRIENDS,
}

@ConsistentCopyVisibility
data class CanonicalPlayerPair private constructor(
    val lowId: UUID,
    val highId: UUID,
) {
    companion object {
        fun of(first: UUID, second: UUID): CanonicalPlayerPair {
            if (first == second) {
                throw DomainRuleException(
                    code = "CANNOT_FRIEND_SELF",
                    message = "You cannot send a friend request to yourself",
                )
            }
            // Canonical lowercase UUID string order matches PostgreSQL unsigned 128-bit uuid < uuid comparison.
            return if (first.toString() < second.toString()) {
                CanonicalPlayerPair(first, second)
            } else {
                CanonicalPlayerPair(second, first)
            }
        }
    }
}

data class Friendship(
    val id: UUID,
    val pair: CanonicalPlayerPair,
    val requesterId: UUID,
    val addresseeId: UUID,
    val status: FriendshipStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acceptedAt: Instant?,
) {
    init {
        val validParticipants = (requesterId == pair.lowId && addresseeId == pair.highId) ||
            (requesterId == pair.highId && addresseeId == pair.lowId)
        if (!validParticipants) {
            throw DomainValidationException("Friendship requester and addressee must match the canonical player pair")
        }
        if (status == FriendshipStatus.PENDING && acceptedAt != null) {
            throw DomainValidationException("Pending friend request must not have acceptedAt")
        }
        if (status == FriendshipStatus.ACCEPTED && acceptedAt == null) {
            throw DomainValidationException("Accepted friendship must record acceptedAt")
        }
    }

    fun involves(playerId: UUID): Boolean = playerId == requesterId || playerId == addresseeId

    fun otherPlayer(playerId: UUID): UUID = when (playerId) {
        requesterId -> addresseeId
        addresseeId -> requesterId
        else -> throw DomainOwnershipException("Player does not participate in this friendship")
    }

    fun relationshipStateFor(viewerId: UUID): RelationshipState {
        if (!involves(viewerId)) {
            return RelationshipState.NONE
        }
        return when (status) {
            FriendshipStatus.ACCEPTED -> RelationshipState.FRIENDS
            FriendshipStatus.PENDING -> if (viewerId == requesterId) {
                RelationshipState.PENDING_SENT
            } else {
                RelationshipState.PENDING_RECEIVED
            }
        }
    }

    fun accept(actingPlayerId: UUID, now: Instant): Friendship {
        if (actingPlayerId != addresseeId) {
            throw DomainOwnershipException("Only the recipient of a friend request can accept it")
        }
        if (status == FriendshipStatus.ACCEPTED) {
            throw DomainConflictException(
                code = "FRIEND_REQUEST_ALREADY_ACCEPTED",
                message = "This friend request has already been accepted",
            )
        }
        return copy(
            status = FriendshipStatus.ACCEPTED,
            updatedAt = now,
            acceptedAt = now,
        )
    }

    fun ensureCanDecline(actingPlayerId: UUID) {
        if (actingPlayerId != addresseeId) {
            throw DomainOwnershipException("Only the recipient of a friend request can decline it")
        }
        if (status != FriendshipStatus.PENDING) {
            throw DomainConflictException(
                code = "FRIEND_REQUEST_NOT_PENDING",
                message = "Only pending friend requests can be declined",
            )
        }
    }

    fun ensureCanCancel(actingPlayerId: UUID) {
        if (actingPlayerId != requesterId) {
            throw DomainOwnershipException("Only the sender of a friend request can cancel it")
        }
        if (status != FriendshipStatus.PENDING) {
            throw DomainConflictException(
                code = "FRIEND_REQUEST_NOT_PENDING",
                message = "Only pending friend requests can be cancelled",
            )
        }
    }

    fun ensureCanRemove(actingPlayerId: UUID) {
        if (!involves(actingPlayerId)) {
            throw DomainOwnershipException("You do not have permission to remove this friendship")
        }
        if (status != FriendshipStatus.ACCEPTED) {
            throw DomainConflictException(
                code = "FRIENDSHIP_NOT_ACTIVE",
                message = "Cannot remove a friend request that has not been accepted",
            )
        }
    }

    companion object {
        fun request(
            id: UUID,
            requesterId: UUID,
            addresseeId: UUID,
            now: Instant,
        ): Friendship {
            val pair = CanonicalPlayerPair.of(requesterId, addresseeId)
            return Friendship(
                id = id,
                pair = pair,
                requesterId = requesterId,
                addresseeId = addresseeId,
                status = FriendshipStatus.PENDING,
                createdAt = now,
                updatedAt = now,
                acceptedAt = null,
            )
        }
    }
}
