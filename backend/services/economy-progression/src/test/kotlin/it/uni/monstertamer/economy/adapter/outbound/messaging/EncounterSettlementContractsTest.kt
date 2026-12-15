package it.uni.monstertamer.economy.adapter.outbound.messaging

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import it.uni.monstertamer.economy.SettlementTestFixtures
import it.uni.monstertamer.economy.application.exception.InvalidSettlementEventException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.BattleMonsterOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement
import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import it.uni.monstertamer.economy.application.port.outbound.TeamMemberSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class EncounterSettlementContractsTest {
    private val objectMapper: ObjectMapper = ObjectMapper()
        .findAndRegisterModules()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    private val mapper = EncounterSettlementContractMapper(objectMapper)

    @Test
    fun `decodeEnvelope encodeCommand and decodeStoredCommand preserve chronological knockedOutOrder`() {
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val base = SettlementTestFixtures.command(outcome = EncounterOutcome.DEFEAT)
        val firstMember = base.teamSnapshot.single()
        val secondMember = TeamMemberSnapshot(
            slotPosition = 2,
            ownedMonsterId = m2,
            speciesId = firstMember.speciesId,
            speciesCode = firstMember.speciesCode,
            speciesName = firstMember.speciesName,
            elementType = firstMember.elementType,
            imageUrl = firstMember.imageUrl,
            level = 2,
            initialHp = 90,
            remainingHp = 0,
            maxHp = 90,
            attack = 20,
            speed = 20,
            abilities = firstMember.abilities,
        )
        val command = base.copy(
            teamMonsters = listOf(BattleMonsterOutcome(m1, 0), BattleMonsterOutcome(m2, 0)),
            knockedOutOrder = listOf(m2, m1),
            teamSnapshot = listOf(firstMember.copy(ownedMonsterId = m1, remainingHp = 0), secondMember),
        )

        val envelopeJson = wrapInEnvelope(command, objectMapper.readTree(mapper.encodeCommand(command)))
        val (decoded, canonicalPayload) = mapper.decodeEnvelope(envelopeJson)
        assertEquals(listOf(m2, m1), decoded.knockedOutOrder)

        val reencoded = mapper.encodeCommand(decoded)
        val reloaded = mapper.decodeStoredCommand(reencoded, decoded.eventId, decoded.correlationId, decoded.causationId)
        assertEquals(listOf(m2, m1), reloaded.knockedOutOrder)
        assertTrue(canonicalPayload.contains(m2.toString()))
    }

    @Test
    fun `decodeEnvelope accepts legacy v1 event omitting knockedOutOrder`() {
        val command = SettlementTestFixtures.command(outcome = EncounterOutcome.VICTORY)
        val payloadTree = objectMapper.readTree(mapper.encodeCommand(command)) as com.fasterxml.jackson.databind.node.ObjectNode
        payloadTree.remove("knockedOutOrder")
        val envelopeJson = wrapInEnvelope(command, payloadTree)

        val (decoded, _) = mapper.decodeEnvelope(envelopeJson)
        assertEquals(emptyList<UUID>(), decoded.knockedOutOrder)

        val nullTree = payloadTree.deepCopy().apply { putNull("knockedOutOrder") }
        val (decodedNull, _) = mapper.decodeEnvelope(wrapInEnvelope(command, nullTree))
        assertEquals(emptyList<UUID>(), decodedNull.knockedOutOrder)
    }

    @Test
    fun `decodeEnvelope rejects invalid knockedOutOrder combinations`() {
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val base = SettlementTestFixtures.command(outcome = EncounterOutcome.FLIGHT)
        val member1 = base.teamSnapshot.single().copy(ownedMonsterId = m1, remainingHp = 0)
        val member2 = member1.copy(slotPosition = 2, ownedMonsterId = m2, remainingHp = 40)

        val duplicateOrder = base.copy(
            teamMonsters = listOf(BattleMonsterOutcome(m1, 0), BattleMonsterOutcome(m2, 40)),
            knockedOutOrder = listOf(m1, m1),
            teamSnapshot = listOf(member1, member2),
        )
        assertThrows(InvalidSettlementEventException::class.java) {
            mapper.decodeEnvelope(wrapInEnvelope(duplicateOrder))
        }

        val unknownMonster = duplicateOrder.copy(knockedOutOrder = listOf(UUID.randomUUID()))
        assertThrows(InvalidSettlementEventException::class.java) {
            mapper.decodeEnvelope(wrapInEnvelope(unknownMonster))
        }

        val livingMonsterInOrder = duplicateOrder.copy(knockedOutOrder = listOf(m2))
        assertThrows(InvalidSettlementEventException::class.java) {
            mapper.decodeEnvelope(wrapInEnvelope(livingMonsterInOrder))
        }

        val flightPenaltyInOrder = duplicateOrder.copy(
            knockedOutOrder = listOf(m1),
            flightPenaltyMonsterId = m1,
        )
        assertThrows(InvalidSettlementEventException::class.java) {
            mapper.decodeEnvelope(wrapInEnvelope(flightPenaltyInOrder))
        }
    }

    @Test
    fun `settlementCompleted emits walletTransactionId and preserves upgradedMonster previousLevel`() {
        val command = SettlementTestFixtures.command(outcome = EncounterOutcome.VICTORY, opponentLevel = 6)
        val settlementId = UUID.randomUUID()
        val walletTxId = UUID.randomUUID()
        val now = Instant.parse("2026-12-12T12:05:00Z")
        val upgradedId = UUID.randomUUID()

        val settlement = EncounterSettlement(
            id = settlementId,
            command = command,
            rewardRule = SettlementTestFixtures.rewardRule,
            status = SettlementStatus.COMPLETED,
            baseRewardCoins = 125L,
            duplicateBonusCoins = 0L,
            walletTransactionId = walletTxId,
            consequenceResult = CollectionConsequenceResult(
                operationId = UUID.randomUUID(),
                acquisitionOutcome = AcquisitionOutcome.UPGRADED,
                rawPayloadJson = """
                    {
                      "operationId":"${UUID.randomUUID()}",
                      "encounterId":"${command.encounterId}",
                      "playerId":"${command.playerId}",
                      "outcome":"VICTORY",
                      "acquisitionOutcome":"UPGRADED",
                      "acquiredMonster":null,
                      "upgradedMonster":{
                        "id":"$upgradedId",
                        "playerId":"${command.playerId}",
                        "speciesId":"${command.opponentSnapshot.speciesId}",
                        "speciesCode":"pyrokit",
                        "speciesName":"Pyrokit",
                        "elementType":"FIRE",
                        "imageUrl":"/pyrokit.svg",
                        "level":6,
                        "previousLevel":3,
                        "currentHp":120,
                        "maxHp":150,
                        "attack":40,
                        "speed":36,
                        "status":"AVAILABLE",
                        "inTeam":false,
                        "teamSlotPosition":null,
                        "abilities":[],
                        "acquiredAt":"2026-12-12T09:00:00Z",
                        "updatedAt":"2026-12-12T12:05:00Z"
                      },
                      "duplicateSpeciesId":null,
                      "lostMonsterIds":[],
                      "knockedDownMonsters":[]
                    }
                """.trimIndent(),
            ),
            recoveryAttempts = 0,
        )

        val serialized = mapper.settlementCompleted(settlement, UUID.randomUUID(), now)
        val root = objectMapper.readTree(serialized.payloadJson)
        val payload = root.get("payload")
        assertEquals(walletTxId.toString(), payload.get("reward").get("walletTransactionId").asText())
        assertEquals(3, payload.get("consequences").get("upgradedMonster").get("previousLevel").asInt())

        val zeroRewardCommand = SettlementTestFixtures.command(outcome = EncounterOutcome.FLIGHT)
        val zeroSettlement = EncounterSettlement(
            id = UUID.randomUUID(),
            command = zeroRewardCommand,
            rewardRule = SettlementTestFixtures.rewardRule,
            status = SettlementStatus.COMPLETED,
            baseRewardCoins = 0L,
            duplicateBonusCoins = 0L,
            walletTransactionId = null,
            consequenceResult = CollectionConsequenceResult(
                operationId = UUID.randomUUID(),
                acquisitionOutcome = AcquisitionOutcome.NONE,
                rawPayloadJson = """{"operationId":"${UUID.randomUUID()}","encounterId":"${zeroRewardCommand.encounterId}","playerId":"${zeroRewardCommand.playerId}","outcome":"FLIGHT","acquisitionOutcome":"NONE","lostMonsterIds":[],"knockedDownMonsters":[]}""",
            ),
            recoveryAttempts = 0,
        )
        val zeroSerialized = mapper.settlementCompleted(zeroSettlement, UUID.randomUUID(), now)
        val zeroRewardNode = objectMapper.readTree(zeroSerialized.payloadJson).get("payload").get("reward")
        assertEquals(0L, zeroRewardNode.get("totalCoins").asLong())
        assertTrue(zeroRewardNode.get("walletTransactionId").isNull)
        assertNull(zeroSettlement.walletTransactionId)
    }

    private fun wrapInEnvelope(
        command: EncounterCompletedCommand,
        payloadNode: com.fasterxml.jackson.databind.JsonNode = objectMapper.readTree(mapper.encodeCommand(command)),
    ): String {
        val envelope = objectMapper.createObjectNode().apply {
            put("eventId", command.eventId.toString())
            put("eventType", EncounterSettlementContractMapper.COMPLETED_EVENT_TYPE)
            put("eventVersion", EncounterSettlementContractMapper.COMPLETED_EVENT_VERSION)
            put("occurredAt", command.completedAt.toString())
            put("aggregateId", command.encounterId.toString())
            put("correlationId", command.correlationId)
            put("causationId", command.causationId)
            set<com.fasterxml.jackson.databind.JsonNode>("payload", payloadNode)
        }
        return objectMapper.writeValueAsString(envelope)
    }
}
