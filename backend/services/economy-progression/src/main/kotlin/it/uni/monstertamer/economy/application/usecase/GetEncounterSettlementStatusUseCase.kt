package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.InvalidEncounterIdException
import it.uni.monstertamer.economy.application.exception.SettlementNotFoundException
import it.uni.monstertamer.economy.application.exception.SettlementOwnershipViolationException
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.result.EncounterSettlementStatusResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class GetEncounterSettlementStatusUseCase(
    private val settlementRepository: EncounterSettlementRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(playerId: UUID, rawEncounterId: String?): EncounterSettlementStatusResult {
        val encounterId = PurchaseRequestSupport.parseCanonicalUuid(rawEncounterId) {
            throw InvalidEncounterIdException()
        }
        val settlement = settlementRepository.findByEncounterId(encounterId)
            ?: throw SettlementNotFoundException(encounterId)
        if (settlement.playerId != playerId) {
            throw SettlementOwnershipViolationException(encounterId)
        }
        return EncounterSettlementStatusResult(
            encounterId = settlement.encounterId,
            settlementId = settlement.settlementId,
            status = settlement.status,
            outcome = settlement.outcome,
            completedAt = settlement.completedAt,
            settledAt = settlement.settledAt,
            rewards = settlement.rewards,
            consequences = settlement.consequences,
        )
    }
}
