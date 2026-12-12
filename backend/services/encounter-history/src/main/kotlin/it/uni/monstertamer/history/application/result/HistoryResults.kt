package it.uni.monstertamer.history.application.result

import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry

enum class RecordHistoryStatus {
    RECORDED,
    DUPLICATE_EVENT,
    DUPLICATE_ENCOUNTER,
}

data class RecordEncounterHistoryResult(
    val status: RecordHistoryStatus,
    val entry: EncounterHistoryEntry?,
)

data class EncounterHistoryPageResult(
    val entries: List<EncounterHistoryEntry>,
    val totalCount: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)
