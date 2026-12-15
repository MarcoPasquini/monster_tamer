package it.uni.monstertamer.economy

import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.economy.application.exception.SettlementConflictException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.usecase.IntakeEncounterSettlementUseCase
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyTestProfile::class)
class EconomySettlementPersistenceTest {
    @Inject
    lateinit var intake: IntakeEncounterSettlementUseCase

    @Inject
    lateinit var settlementRepository: EncounterSettlementRepository

    @Inject
    lateinit var entityManager: EntityManager

    @Inject
    lateinit var objectMapper: ObjectMapper

    @Test
    fun `settlement is naturally idempotent and completes wallet ledger and outbox once`() {
        val now = Instant.parse("2026-12-12T12:00:00Z")
        val command = SettlementTestFixtures.command(opponentMaxHp = 100, threshold = 1)
        intake.execute(command, "same-payload", now)
        intake.execute(command, "same-payload", now)
        intake.execute(command.copy(eventId = UUID.randomUUID()), "same-payload", now)
        assertThrows(SettlementConflictException::class.java) {
            intake.execute(command.copy(eventId = UUID.randomUUID()), "different-payload", now)
        }

        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.encounter_settlements WHERE encounter_id = '${command.encounterId}'"))
        val settlementId = UUID.fromString(
            entityManager.createNativeQuery(
                "SELECT id FROM economy_progression.encounter_settlements WHERE encounter_id = '${command.encounterId}'",
            ).singleResult.toString(),
        )
        assertEquals(2, scalar("SELECT COUNT(*) FROM economy_progression.settlement_processed_events WHERE settlement_id = '$settlementId'"))
        val consequence = CollectionConsequenceResult(
            operationId = UUID.randomUUID(),
            acquisitionOutcome = AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE,
            rawPayloadJson = """{"operationId":"${UUID.randomUUID()}","encounterId":"${command.encounterId}","playerId":"${command.playerId}","outcome":"VICTORY","acquisitionOutcome":"DUPLICATE_BONUS_ELIGIBLE"}""",
        )
        val claimed = settlementRepository.claimNext(now, now.plusSeconds(60))!!
        val applied = settlementRepository.recordCollectionApplied(settlementId, consequence, 125, 63, now)
        settlementRepository.complete(applied, now)
        settlementRepository.complete(applied, now)

        assertEquals(188, scalar("SELECT balance_coins FROM economy_progression.wallets WHERE player_id = '${command.playerId}'"))
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.wallet_transactions WHERE operation_reference = '$settlementId'"))
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.economy_outbox_events WHERE aggregate_id = '$settlementId'"))
        val payload = entityManager.createNativeQuery(
            "SELECT payload FROM economy_progression.economy_outbox_events WHERE aggregate_id = '$settlementId'",
        ).singleResult.toString()
        val root = objectMapper.readTree(payload)
        assertEquals("encounter.settlement.completed.v1", root.get("eventType").asText())
        assertEquals(command.encounterId.toString(), root.get("payload").get("encounterId").asText())
        assertEquals(125, root.get("payload").get("reward").get("baseCoins").asLong())
        assertEquals(63, root.get("payload").get("reward").get("duplicateBonusCoins").asLong())
        assertEquals(188, root.get("payload").get("reward").get("totalCoins").asLong())
        assertEquals("DUPLICATE_BONUS_ELIGIBLE", root.get("payload").get("consequences").get("acquisitionOutcome").asText())
        assertEquals(settlementId.toString(), root.get("aggregateId").asText())
        assertEquals(claimed.id.toString(), root.get("payload").get("settlementId").asText())
    }

    private fun scalar(sql: String): Long = (entityManager.createNativeQuery(sql).singleResult as Number).toLong()
}
