package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
import it.uni.monstertamer.profile.application.result.PlayerProfileResult
import it.uni.monstertamer.profile.application.result.PublicPlayerSummary
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.FactionOption
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.PlayerTimezone
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class TransactionRunner {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun <T> inNewTransaction(block: () -> T): T = block()
}

@ApplicationScoped
class ProfileViewAssembler(
    private val avatarRepository: AvatarRepository,
    private val factionRepository: FactionRepository,
) {
    fun toProfileResult(
        playerId: UUID,
        profile: PlayerProfile?,
        latestInitialization: GameInitialization?,
    ): PlayerProfileResult {
        if (profile == null) {
            return PlayerProfileResult(
                playerId = playerId,
                displayName = null,
                avatar = null,
                faction = null,
                timezone = PlayerTimezone.UTC.zoneId,
                initialized = false,
                initializationStatus = latestInitialization?.status?.name ?: NOT_STARTED_STATUS,
                initializedAt = null,
                version = 0L,
                createdAt = null,
                updatedAt = null,
            )
        }
        val avatar = profile.avatarId?.let { avatarRepository.findByIds(setOf(it))[it] }
        val faction = profile.factionId?.let { factionRepository.findByIds(setOf(it))[it] }
        val status = when {
            profile.initialized -> COMPLETED_STATUS
            latestInitialization != null -> latestInitialization.status.name
            else -> NOT_STARTED_STATUS
        }
        return PlayerProfileResult(
            playerId = profile.playerId,
            displayName = profile.displayName?.value,
            avatar = avatar,
            faction = faction,
            timezone = profile.timezone.zoneId,
            initialized = profile.initialized,
            initializationStatus = status,
            initializedAt = profile.initializedAt,
            version = profile.version,
            createdAt = profile.createdAt,
            updatedAt = profile.updatedAt,
        )
    }

    fun toPublicSummaries(profiles: Collection<PlayerProfile>): Map<UUID, PublicPlayerSummary> {
        if (profiles.isEmpty()) {
            return emptyMap()
        }
        val avatarIds = profiles.mapNotNull { it.avatarId }.toSet()
        val factionIds = profiles.mapNotNull { it.factionId }.toSet()
        val avatars: Map<UUID, AvatarOption> = if (avatarIds.isEmpty()) {
            emptyMap()
        } else {
            avatarRepository.findByIds(avatarIds)
        }
        val factions: Map<UUID, FactionOption> = if (factionIds.isEmpty()) {
            emptyMap()
        } else {
            factionRepository.findByIds(factionIds)
        }
        return profiles.associate { profile ->
            profile.playerId to PublicPlayerSummary(
                playerId = profile.playerId,
                displayName = profile.displayName?.value,
                avatar = profile.avatarId?.let { avatars[it] },
                faction = profile.factionId?.let { factions[it] },
            )
        }
    }

    fun fallbackPublicSummary(playerId: UUID): PublicPlayerSummary = PublicPlayerSummary(
        playerId = playerId,
        displayName = null,
        avatar = null,
        faction = null,
    )

    companion object {
        const val NOT_STARTED_STATUS = "NOT_STARTED"
        private const val COMPLETED_STATUS = "COMPLETED"
    }
}
