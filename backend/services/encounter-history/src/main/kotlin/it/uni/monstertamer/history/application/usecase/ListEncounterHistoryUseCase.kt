package it.uni.monstertamer.history.application.usecase

import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.query.ListEncounterHistoryQuery
import it.uni.monstertamer.history.application.result.EncounterHistoryPageResult
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class ListEncounterHistoryUseCase(
    private val historyRepository: EncounterHistoryRepository,
) {
    fun execute(query: ListEncounterHistoryQuery): EncounterHistoryPageResult {
        val totalCount = historyRepository.countByPlayerId(query.playerId, query.outcome)
        val entries = if (totalCount == 0L || query.offset.toLong() >= totalCount) {
            emptyList()
        } else {
            historyRepository.findPageByPlayerId(
                playerId = query.playerId,
                outcome = query.outcome,
                limit = query.limit,
                offset = query.offset,
            )
        }
        val hasMore = query.offset.toLong() + entries.size.toLong() < totalCount
        return EncounterHistoryPageResult(
            entries = entries,
            totalCount = totalCount,
            limit = query.limit,
            offset = query.offset,
            hasMore = hasMore,
        )
    }
}
