package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.exception.OwnershipViolationException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import it.uni.monstertamer.profile.application.query.GetInitializationStatusQuery
import it.uni.monstertamer.profile.application.query.GetMyProfileQuery
import it.uni.monstertamer.profile.application.query.GetPlayerProfileQuery
import it.uni.monstertamer.profile.application.query.SearchPlayersQuery
import it.uni.monstertamer.profile.application.result.InitializationStatusResult
import it.uni.monstertamer.profile.application.result.PlayerProfileResult
import it.uni.monstertamer.profile.application.result.PlayerSearchItemResult
import it.uni.monstertamer.profile.application.result.PlayerSearchResult
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.RelationshipState
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.Locale

@ApplicationScoped
class ListAvatarsUseCase(
    private val avatarRepository: AvatarRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(): List<AvatarOption> = avatarRepository.findAllActive()
}

@ApplicationScoped
class ListFactionsUseCase(
    private val factionRepository: FactionRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(): List<FactionOption> = factionRepository.findAllActive()
}

@ApplicationScoped
class GetMyProfileUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val gameInitializationRepository: GameInitializationRepository,
    private val assembler: ProfileViewAssembler,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetMyProfileQuery): PlayerProfileResult {
        val profile = playerProfileRepository.findByPlayerId(query.playerId)
        val latestInit = gameInitializationRepository.findLatestByPlayerId(query.playerId)
        return assembler.toProfileResult(query.playerId, profile, latestInit)
    }
}

@ApplicationScoped
class GetPlayerProfileUseCase(
    private val getMyProfileUseCase: GetMyProfileUseCase,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetPlayerProfileQuery): PlayerProfileResult {
        if (query.authenticatedPlayerId != query.targetPlayerId) {
            throw OwnershipViolationException("You do not have permission to view another player's private profile")
        }
        return getMyProfileUseCase.execute(GetMyProfileQuery(query.authenticatedPlayerId))
    }
}

@ApplicationScoped
class GetInitializationStatusUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val gameInitializationRepository: GameInitializationRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetInitializationStatusQuery): InitializationStatusResult {
        val profile = playerProfileRepository.findByPlayerId(query.playerId)
        val latest = gameInitializationRepository.findLatestByPlayerId(query.playerId)
        if (latest == null) {
            return InitializationStatusResult(
                operationId = null,
                playerId = query.playerId,
                status = ProfileViewAssembler.NOT_STARTED_STATUS,
                initialized = profile?.initialized ?: false,
                starterSpeciesIds = emptyList(),
                starterOperationId = null,
                grantedStarters = emptyList(),
                walletBalanceCoins = null,
                attemptCount = 0,
                failureCode = null,
                failureReason = null,
                createdAt = null,
                updatedAt = null,
                completedAt = null,
            )
        }
        return InitializationStatusResult(
            operationId = latest.id,
            playerId = latest.playerId,
            status = latest.status.name,
            initialized = profile?.initialized ?: false,
            starterSpeciesIds = latest.starterSpeciesIds,
            starterOperationId = latest.starterOperationId,
            grantedStarters = latest.grantedStarters,
            walletBalanceCoins = latest.walletBalanceCoins,
            attemptCount = latest.attemptCount,
            failureCode = latest.failureCode,
            failureReason = latest.failureReason,
            createdAt = latest.createdAt,
            updatedAt = latest.updatedAt,
            completedAt = latest.completedAt,
        )
    }
}

@ApplicationScoped
class SearchPlayersUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val friendshipRepository: FriendshipRepository,
    private val policySettings: ProfilePolicySettings,
    private val assembler: ProfileViewAssembler,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: SearchPlayersQuery): PlayerSearchResult {
        val trimmed = query.rawQuery?.trim().orEmpty()
        if (trimmed.length < MIN_QUERY_LENGTH || trimmed.length > MAX_QUERY_LENGTH) {
            throw DomainValidationException(
                "Search query must be between $MIN_QUERY_LENGTH and $MAX_QUERY_LENGTH characters",
                "query",
            )
        }
        val effectiveLimit = query.limit ?: policySettings.defaultSearchLimit()
        val maxLimit = policySettings.maxSearchLimit()
        if (effectiveLimit < 1 || effectiveLimit > maxLimit) {
            throw DomainValidationException("limit must be between 1 and $maxLimit", "limit")
        }

        val normalizedQuery = trimmed.lowercase(Locale.ROOT)
        val matches = playerProfileRepository.searchByDisplayName(
            normalizedQuery = normalizedQuery,
            excludePlayerId = query.authenticatedPlayerId,
            limit = effectiveLimit,
        )
        if (matches.isEmpty()) {
            return PlayerSearchResult(query = trimmed, players = emptyList(), totalCount = 0)
        }

        val summaries = assembler.toPublicSummaries(matches)
        val relationshipsByOther = friendshipRepository
            .findAllBetweenPlayerAndTargets(
                playerId = query.authenticatedPlayerId,
                targetIds = matches.map { it.playerId }.toSet(),
            )
            .associateBy { it.otherPlayer(query.authenticatedPlayerId) }

        val items = matches.map { match ->
            val friendship = relationshipsByOther[match.playerId]
            PlayerSearchItemResult(
                player = summaries[match.playerId] ?: assembler.fallbackPublicSummary(match.playerId),
                relationshipStatus = friendship?.relationshipStateFor(query.authenticatedPlayerId)
                    ?: RelationshipState.NONE,
                friendshipId = friendship?.id,
            )
        }
        return PlayerSearchResult(
            query = trimmed,
            players = items,
            totalCount = items.size,
        )
    }

    companion object {
        private const val MIN_QUERY_LENGTH = 2
        private const val MAX_QUERY_LENGTH = 32
    }
}
