package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.command.AcceptFriendRequestCommand
import it.uni.monstertamer.profile.application.command.CancelFriendRequestCommand
import it.uni.monstertamer.profile.application.command.DeclineFriendRequestCommand
import it.uni.monstertamer.profile.application.command.RemoveFriendCommand
import it.uni.monstertamer.profile.application.command.SendFriendRequestCommand
import it.uni.monstertamer.profile.application.exception.FriendshipNotFoundException
import it.uni.monstertamer.profile.application.exception.OwnershipViolationException
import it.uni.monstertamer.profile.application.exception.PlayerProfileNotFoundException
import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.query.GetFriendshipQuery
import it.uni.monstertamer.profile.application.query.ListFriendsQuery
import it.uni.monstertamer.profile.application.result.FriendsOverviewResult
import it.uni.monstertamer.profile.application.result.FriendshipItemResult
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainOwnershipException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.FriendshipStatus
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class ListFriendsUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerProfileRepository: PlayerProfileRepository,
    private val assembler: ProfileViewAssembler,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: ListFriendsQuery): FriendsOverviewResult {
        val all = friendshipRepository.findAllForPlayer(query.playerId)
        if (all.isEmpty()) {
            return FriendsOverviewResult(
                friends = emptyList(),
                receivedRequests = emptyList(),
                sentRequests = emptyList(),
            )
        }
        val otherIds = all.map { it.otherPlayer(query.playerId) }.toSet()
        val profiles = playerProfileRepository.findAllByPlayerIds(otherIds)
        val summaries = assembler.toPublicSummaries(profiles.values)

        val friends = mutableListOf<FriendshipItemResult>()
        val received = mutableListOf<FriendshipItemResult>()
        val sent = mutableListOf<FriendshipItemResult>()

        for (friendship in all) {
            val otherId = friendship.otherPlayer(query.playerId)
            val summary = summaries[otherId] ?: assembler.fallbackPublicSummary(otherId)
            val item = FriendshipItemResult(
                friendshipId = friendship.id,
                status = friendship.status,
                requesterId = friendship.requesterId,
                addresseeId = friendship.addresseeId,
                otherPlayer = summary,
                createdAt = friendship.createdAt,
                updatedAt = friendship.updatedAt,
                acceptedAt = friendship.acceptedAt,
            )
            when {
                friendship.status == FriendshipStatus.ACCEPTED -> friends.add(item)
                friendship.addresseeId == query.playerId -> received.add(item)
                else -> sent.add(item)
            }
        }
        return FriendsOverviewResult(
            friends = friends,
            receivedRequests = received,
            sentRequests = sent,
        )
    }
}

@ApplicationScoped
class GetFriendshipUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerProfileRepository: PlayerProfileRepository,
    private val assembler: ProfileViewAssembler,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetFriendshipQuery): FriendshipItemResult {
        val friendship = friendshipRepository.findById(query.friendshipId)
            ?: throw FriendshipNotFoundException("Friendship '${query.friendshipId}' was not found")
        if (!friendship.involves(query.authenticatedPlayerId)) {
            throw OwnershipViolationException("You do not have permission to view this friendship")
        }
        val otherId = friendship.otherPlayer(query.authenticatedPlayerId)
        val otherProfile = playerProfileRepository.findByPlayerId(otherId)
        val summary = otherProfile?.let { assembler.toPublicSummaries(listOf(it))[otherId] }
            ?: assembler.fallbackPublicSummary(otherId)
        return FriendshipItemResult(
            friendshipId = friendship.id,
            status = friendship.status,
            requesterId = friendship.requesterId,
            addresseeId = friendship.addresseeId,
            otherPlayer = summary,
            createdAt = friendship.createdAt,
            updatedAt = friendship.updatedAt,
            acceptedAt = friendship.acceptedAt,
        )
    }
}

@ApplicationScoped
class SendFriendRequestUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val friendshipRepository: FriendshipRepository,
    private val playerLockPort: PlayerLockPort,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
    private val assembler: ProfileViewAssembler,
) {
    fun execute(command: SendFriendRequestCommand): FriendshipItemResult {
        val pair = CanonicalPlayerPair.of(command.requesterId, command.targetPlayerId)

        return transactionRunner.inNewTransaction {
            playerLockPort.acquirePairLock(pair)

            val now = clockPort.now()
            val existingRequester = playerProfileRepository.findByPlayerIdForUpdate(command.requesterId)
            if (existingRequester == null || !existingRequester.initialized) {
                throw DomainRuleException(
                    code = "PLAYER_NOT_INITIALIZED",
                    message = "Complete game initialization before sending friend requests",
                )
            }

            val targetProfile = playerProfileRepository.findByPlayerIdForUpdate(command.targetPlayerId)
                ?.takeIf(PlayerProfile::initialized)
                ?: throw PlayerProfileNotFoundException(command.targetPlayerId)

            val syncedRequester = existingRequester.projectUsername(command.requesterUsername, now)
            if (syncedRequester !== existingRequester) {
                playerProfileRepository.save(syncedRequester)
            }

            val existing = friendshipRepository.findByPair(pair)
            if (existing != null) {
                when (existing.status) {
                    FriendshipStatus.ACCEPTED -> throw DomainConflictException(
                        code = "ALREADY_FRIENDS",
                        message = "You are already friends with this player",
                    )
                    FriendshipStatus.PENDING -> throw DomainConflictException(
                        code = "FRIEND_REQUEST_ALREADY_EXISTS",
                        message = "A pending friend request already exists between these players",
                    )
                }
            }

            val created = Friendship.request(
                id = UUID.randomUUID(),
                requesterId = command.requesterId,
                addresseeId = command.targetPlayerId,
                now = now,
            )
            val saved = friendshipRepository.save(created)
            val summary = assembler.toPublicSummaries(listOf(targetProfile))[targetProfile.playerId]
                ?: assembler.fallbackPublicSummary(targetProfile.playerId, targetProfile.username)
            FriendshipItemResult(
                friendshipId = saved.id,
                status = saved.status,
                requesterId = saved.requesterId,
                addresseeId = saved.addresseeId,
                otherPlayer = summary,
                createdAt = saved.createdAt,
                updatedAt = saved.updatedAt,
                acceptedAt = saved.acceptedAt,
            )
        }
    }
}

@ApplicationScoped
class AcceptFriendRequestUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerProfileRepository: PlayerProfileRepository,
    private val playerLockPort: PlayerLockPort,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
    private val assembler: ProfileViewAssembler,
) {
    fun execute(command: AcceptFriendRequestCommand): FriendshipItemResult {
        val saved = transactionRunner.inNewTransaction {
            val existing = friendshipRepository.findById(command.friendshipId)
                ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
            playerLockPort.acquirePairLock(existing.pair)

            val locked = friendshipRepository.findById(command.friendshipId)
                ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
            val now = clockPort.now()
            val accepted = try {
                locked.accept(command.actingPlayerId, now)
            } catch (exception: DomainOwnershipException) {
                throw OwnershipViolationException(exception.message, exception)
            }

            val actingProfile = playerProfileRepository.findByPlayerIdForUpdate(command.actingPlayerId)
            if (actingProfile != null) {
                val syncedActing = actingProfile.projectUsername(command.actingUsername, now)
                if (syncedActing !== actingProfile) {
                    playerProfileRepository.save(syncedActing)
                }
            }

            if (accepted === locked) {
                locked
            } else {
                friendshipRepository.save(accepted)
            }
        }
        val otherId = saved.otherPlayer(command.actingPlayerId)
        val otherProfile = playerProfileRepository.findByPlayerId(otherId)
        val summary = otherProfile?.let { assembler.toPublicSummaries(listOf(it))[otherId] }
            ?: assembler.fallbackPublicSummary(otherId)
        return FriendshipItemResult(
            friendshipId = saved.id,
            status = saved.status,
            requesterId = saved.requesterId,
            addresseeId = saved.addresseeId,
            otherPlayer = summary,
            createdAt = saved.createdAt,
            updatedAt = saved.updatedAt,
            acceptedAt = saved.acceptedAt,
        )
    }
}

@ApplicationScoped
class DeclineFriendRequestUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerLockPort: PlayerLockPort,
) {
    @Transactional
    fun execute(command: DeclineFriendRequestCommand) {
        val existing = friendshipRepository.findById(command.friendshipId)
            ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
        playerLockPort.acquirePairLock(existing.pair)

        val locked = friendshipRepository.findById(command.friendshipId)
            ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
        try {
            locked.ensureCanDecline(command.actingPlayerId)
        } catch (exception: DomainOwnershipException) {
            throw OwnershipViolationException(exception.message, exception)
        }
        friendshipRepository.delete(locked.id)
    }
}

@ApplicationScoped
class CancelFriendRequestUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerLockPort: PlayerLockPort,
) {
    @Transactional
    fun execute(command: CancelFriendRequestCommand) {
        val existing = friendshipRepository.findById(command.friendshipId)
            ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
        playerLockPort.acquirePairLock(existing.pair)

        val locked = friendshipRepository.findById(command.friendshipId)
            ?: throw FriendshipNotFoundException("Friend request '${command.friendshipId}' was not found")
        try {
            locked.ensureCanCancel(command.actingPlayerId)
        } catch (exception: DomainOwnershipException) {
            throw OwnershipViolationException(exception.message, exception)
        }
        friendshipRepository.delete(locked.id)
    }
}

@ApplicationScoped
class RemoveFriendUseCase(
    private val friendshipRepository: FriendshipRepository,
    private val playerLockPort: PlayerLockPort,
) {
    @Transactional
    fun execute(command: RemoveFriendCommand) {
        val pair = CanonicalPlayerPair.of(command.actingPlayerId, command.friendPlayerId)
        playerLockPort.acquirePairLock(pair)

        val existing = friendshipRepository.findByPair(pair)
            ?: throw FriendshipNotFoundException("No active friendship found with player '${command.friendPlayerId}'")
        try {
            existing.ensureCanRemove(command.actingPlayerId)
        } catch (exception: DomainOwnershipException) {
            throw OwnershipViolationException(exception.message, exception)
        }
        friendshipRepository.delete(existing.id)
    }
}
