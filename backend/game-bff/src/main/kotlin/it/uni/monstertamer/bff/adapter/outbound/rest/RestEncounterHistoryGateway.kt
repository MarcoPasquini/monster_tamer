package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.EncounterHistoryRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterHistoryListDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterHistorySummaryDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamHistoryMonsterHeadlineDto
import it.uni.monstertamer.bff.application.port.outbound.EncounterHistoryGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.EncounterHistoryListSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistorySummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryConsequenceSummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryMonsterHeadlineSnapshot
import it.uni.monstertamer.bff.application.result.HistoryOpponentSummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryRewardSummarySnapshot
import it.uni.monstertamer.bff.application.result.HistoryTeamMemberSummarySnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestEncounterHistoryGateway(
    @RestClient private val client: EncounterHistoryRestClient,
    private val errorSupport: UpstreamErrorSupport,
) : EncounterHistoryGateway {
    override fun listRecentHistory(
        limit: Int,
        correlationId: String,
    ): Uni<UpstreamResult<EncounterHistoryListSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ENCOUNTER_HISTORY,
            operation = "listRecentHistory",
            dtoClass = DownstreamEncounterHistoryListDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                EncounterHistoryListSnapshot(
                    entries = dto.entries.map(::toSummary),
                    totalCount = dto.totalCount,
                    limit = dto.limit,
                    offset = dto.offset,
                    hasMore = dto.hasMore,
                )
            },
            supplier = { client.listEncounters(limit = limit, offset = 0, correlationId = correlationId) },
        )

    override fun getEncounterHistoryById(
        encounterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<EncounterHistorySummarySnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ENCOUNTER_HISTORY,
            operation = "getEncounterHistoryById",
            dtoClass = DownstreamEncounterHistorySummaryDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = ::toSummary,
            supplier = { client.getEncounterById(encounterId = encounterId.toString(), correlationId = correlationId) },
        )

    private fun toSummary(dto: DownstreamEncounterHistorySummaryDto): EncounterHistorySummarySnapshot =
        EncounterHistorySummarySnapshot(
            historyId = UUID.fromString(dto.historyId),
            encounterId = UUID.fromString(dto.encounterId),
            settlementId = UUID.fromString(dto.settlementId),
            playerId = UUID.fromString(dto.playerId),
            outcome = dto.outcome,
            completedAt = dto.completedAt,
            settledAt = dto.settledAt,
            recordedAt = dto.recordedAt,
            totalTurns = dto.totalTurns,
            threshold = dto.threshold,
            opponent = HistoryOpponentSummarySnapshot(
                speciesId = UUID.fromString(dto.opponent.speciesId),
                speciesCode = dto.opponent.speciesCode,
                speciesName = dto.opponent.speciesName,
                elementType = dto.opponent.elementType,
                imageUrl = dto.opponent.imageUrl,
                level = dto.opponent.level,
                threshold = dto.opponent.threshold,
            ),
            team = dto.team.map { member ->
                HistoryTeamMemberSummarySnapshot(
                    slotPosition = member.slotPosition,
                    ownedMonsterId = UUID.fromString(member.ownedMonsterId),
                    speciesId = UUID.fromString(member.speciesId),
                    speciesCode = member.speciesCode,
                    speciesName = member.speciesName,
                    elementType = member.elementType,
                    imageUrl = member.imageUrl,
                    level = member.level,
                    initialHp = member.initialHp,
                    remainingHp = member.remainingHp,
                    maxHp = member.maxHp,
                )
            },
            rewards = HistoryRewardSummarySnapshot(
                totalCoins = dto.rewards.totalCoins,
                baseCoins = dto.rewards.baseCoins,
                duplicateBonusCoins = dto.rewards.duplicateBonusCoins,
                walletTransactionId = dto.rewards.walletTransactionId?.let(UUID::fromString),
            ),
            consequences = HistoryConsequenceSummarySnapshot(
                acquisitionOutcome = dto.consequences.acquisitionOutcome,
                acquiredMonster = dto.consequences.acquiredMonster?.let(::toHeadline),
                upgradedMonster = dto.consequences.upgradedMonster?.let(::toHeadline),
                duplicateSpeciesId = dto.consequences.duplicateSpeciesId?.let(UUID::fromString),
                lostMonsters = dto.consequences.lostMonsters.map(::toHeadline),
                knockedDownMonsters = dto.consequences.knockedDownMonsters.map(::toHeadline),
            ),
        )

    private fun toHeadline(dto: DownstreamHistoryMonsterHeadlineDto): HistoryMonsterHeadlineSnapshot =
        HistoryMonsterHeadlineSnapshot(
            ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
            speciesId = UUID.fromString(dto.speciesId),
            speciesCode = dto.speciesCode,
            speciesName = dto.speciesName,
            elementType = dto.elementType,
            imageUrl = dto.imageUrl,
            level = dto.level,
            previousLevel = dto.previousLevel,
        )
}
