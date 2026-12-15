package it.uni.monstertamer.economy.application.result

import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.SettlementConsequenceSummary
import it.uni.monstertamer.economy.application.port.outbound.SettlementRewardSummary
import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import java.time.Instant
import java.util.UUID

data class EncounterSettlementStatusResult(
    val encounterId: UUID,
    val settlementId: UUID,
    val status: SettlementStatus,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: SettlementRewardSummary?,
    val consequences: SettlementConsequenceSummary?,
)
