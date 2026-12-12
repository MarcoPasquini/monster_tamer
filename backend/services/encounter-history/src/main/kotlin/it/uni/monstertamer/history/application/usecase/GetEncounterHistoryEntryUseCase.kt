package it.uni.monstertamer.history.application.usecase

import it.uni.monstertamer.history.application.exception.HistoryEntryNotFoundException
import it.uni.monstertamer.history.application.exception.OwnershipViolationException
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.query.GetEncounterHistoryEntryQuery
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class GetEncounterHistoryEntryUseCase(
    private val historyRepository: EncounterHistoryRepository,
) {
    fun execute(query: GetEncounterHistoryEntryQuery): EncounterHistoryEntry {
        val entry = historyRepository.findByEncounterId(query.encounterId)
            ?: throw HistoryEntryNotFoundException(query.encounterId)
        if (!entry.isOwnedBy(query.playerId)) {
            throw OwnershipViolationException(query.encounterId)
        }
        return entry
    }
}
