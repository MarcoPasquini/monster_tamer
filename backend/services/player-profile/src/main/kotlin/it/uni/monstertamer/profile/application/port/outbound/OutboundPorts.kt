package it.uni.monstertamer.profile.application.port.outbound

import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import java.time.Duration
import java.time.Instant
import java.util.UUID

interface AvatarRepository {
    fun findAllActive(): List<AvatarOption>
    fun findActiveById(id: UUID): AvatarOption?
    fun findByIds(ids: Set<UUID>): Map<UUID, AvatarOption>
}

interface FactionRepository {
    fun findAllActive(): List<FactionOption>
    fun findActiveById(id: UUID): FactionOption?
    fun findByIds(ids: Set<UUID>): Map<UUID, FactionOption>
}

interface PlayerProfileRepository {
    fun findByPlayerId(playerId: UUID): PlayerProfile?
    fun findByPlayerIdForUpdate(playerId: UUID): PlayerProfile?
    fun findAllByPlayerIds(playerIds: Set<UUID>): Map<UUID, PlayerProfile>
    fun save(profile: PlayerProfile): PlayerProfile
}

interface GameInitializationRepository {
    fun findById(id: UUID): GameInitialization?
    fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): GameInitialization?
    fun findActiveOrCompletedByPlayerId(playerId: UUID): GameInitialization?
    fun findLatestByPlayerId(playerId: UUID): GameInitialization?
    fun claimNextRecoverable(
        now: Instant,
        leaseToken: UUID,
        leaseUntil: Instant,
        maxAttempts: Int,
    ): GameInitialization?
    fun save(initialization: GameInitialization): GameInitialization
}

interface FriendshipRepository {
    fun findById(id: UUID): Friendship?
    fun findByPair(pair: CanonicalPlayerPair): Friendship?
    fun findAllForPlayer(playerId: UUID): List<Friendship>
    fun findAllBetweenPlayerAndTargets(playerId: UUID, targetIds: Set<UUID>): List<Friendship>
    fun save(friendship: Friendship): Friendship
    fun delete(id: UUID)
}

interface PlayerLockPort {
    fun acquirePlayerLock(playerId: UUID)
    fun acquirePairLock(pair: CanonicalPlayerPair)
}

data class StarterGrantReceipt(
    val operationId: UUID,
    val starters: List<GrantedStarterSnapshot>,
)

interface CollectionStarterGateway {
    fun grantStarters(
        operationId: UUID,
        playerId: UUID,
        speciesIds: List<UUID>,
    ): StarterGrantReceipt
}

data class WalletInitializationReceipt(
    val operationId: UUID,
    val balanceCoins: Long,
)

interface EconomyWalletGateway {
    fun initializeWallet(operationId: UUID, playerId: UUID): WalletInitializationReceipt
}

data class IamAccountSummary(
    val accountId: UUID,
    val username: String,
)

data class IamAccountSearchPage(
    val accounts: List<IamAccountSummary>,
    val totalCount: Long,
)

interface IamAccountGateway {
    fun searchAccountsByUsername(
        query: String,
        excludeAccountId: UUID,
        limit: Int,
    ): IamAccountSearchPage

    fun findAccountById(accountId: UUID): IamAccountSummary?

    fun findAccountsByIds(accountIds: Set<UUID>): Map<UUID, IamAccountSummary>
}

interface ClockPort {
    fun now(): Instant
}

interface ProfilePolicySettings {
    fun maxStarterCount(): Int
    fun initializationLeaseDuration(): Duration
    fun initializationRecoveryMaxAttempts(): Int
    fun initializationRecoveryBatchSize(): Int
    fun defaultSearchLimit(): Int
    fun maxSearchLimit(): Int
}
