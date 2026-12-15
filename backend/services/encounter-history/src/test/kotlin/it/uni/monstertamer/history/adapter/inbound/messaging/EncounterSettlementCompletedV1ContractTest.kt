package it.uni.monstertamer.history.adapter.inbound.messaging

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import it.uni.monstertamer.history.TestHistoryFixtures
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class EncounterSettlementCompletedV1ContractTest {
    private val objectMapper: ObjectMapper = ObjectMapper()
        .findAndRegisterModules()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    private val parser = EncounterSettlementCompletedV1Parser(objectMapper)

    @Test
    fun `parses valid v1 settlement event and ignores forward-compatible unknown optional fields`() {
        val original = TestHistoryFixtures.victoryAcquiredCommand()
        val json = TestHistoryFixtures.toSettlementEventJson(
            command = original,
            extraEnvelopeFields = mapOf("producerRegion" to "eu-south-1"),
            extraPayloadFields = mapOf("rewardFormulaVersion" to 2, "futureHint" to mapOf("nested" to true)),
        )

        val parsed = parser.parse(json)
        assertEquals(original.eventId, parsed.eventId)
        assertEquals(original.encounterId, parsed.encounterId)
        assertEquals(original.settlementId, parsed.settlementId)
        assertEquals(original.playerId, parsed.playerId)
        assertEquals(EncounterOutcome.VICTORY, parsed.outcome)
        assertEquals(original.rewards, parsed.rewards)
        assertEquals(original.consequences, parsed.consequences)
    }

    @Test
    fun `resolves lostMonsters snapshots from teamSnapshot when payload supplies lostMonsterIds`() {
        val defeat = TestHistoryFixtures.defeatCommand()
        val json = TestHistoryFixtures.toSettlementEventJson(
            command = defeat,
            useLostMonsterIdsOnly = true,
        )

        val parsed = parser.parse(json)
        assertEquals(1, parsed.consequences.lostMonsters.size)
        val lost = parsed.consequences.lostMonsters.single()
        assertEquals(defeat.consequences.lostMonsters.single().ownedMonsterId, lost.ownedMonsterId)
        assertEquals("aquafin", lost.speciesCode)
        assertEquals(5, lost.level)
    }

    @Test
    fun `parses exact wire payload emitted by economy-progression settlement outbox`() {
        val eventId = UUID.randomUUID()
        val settlementId = UUID.randomUUID()
        val encounterId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val teamMonsterId = UUID.randomUUID()
        val acquiredMonsterId = UUID.randomUUID()
        val walletTransactionId = UUID.randomUUID()
        val operationId = UUID.randomUUID()
        val economyPayload = """
            {
              "eventId": "$eventId",
              "eventType": "encounter.settlement.completed.v1",
              "eventVersion": 1,
              "occurredAt": "2026-12-12T10:00:05Z",
              "aggregateId": "$settlementId",
              "correlationId": "corr-economy-wire",
              "causationId": "${UUID.randomUUID()}",
              "payload": {
                "settlementId": "$settlementId",
                "encounterId": "$encounterId",
                "playerId": "$playerId",
                "completedAt": "2026-12-12T10:00:00Z",
                "outcome": "VICTORY",
                "totalTurns": 3,
                "threshold": 1,
                "reward": {
                  "baseCoins": 3000000125,
                  "duplicateBonusCoins": 0,
                  "totalCoins": 3000000125,
                  "ruleVersion": 1,
                  "walletTransactionId": "$walletTransactionId"
                },
                "teamSnapshot": [
                  {
                    "slotPosition": 1,
                    "ownedMonsterId": "$teamMonsterId",
                    "speciesId": "${TestHistoryFixtures.AQUAFIN_SPECIES_ID}",
                    "speciesCode": "aquafin",
                    "speciesName": "Aquafin",
                    "elementType": "WATER",
                    "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                    "level": 5,
                    "initialHp": 135,
                    "remainingHp": 90,
                    "maxHp": 135,
                    "attack": 32,
                    "speed": 34,
                    "abilities": [
                      {
                        "id": "${TestHistoryFixtures.AQUA_JET_ID}",
                        "code": "aqua-jet",
                        "name": "Aqua Jet",
                        "type": "WATER",
                        "power": 55,
                        "accuracy": 100,
                        "description": "High-speed water strike."
                      }
                    ]
                  }
                ],
                "opponentSnapshot": {
                  "speciesId": "${TestHistoryFixtures.PYROKIT_SPECIES_ID}",
                  "speciesCode": "pyrokit",
                  "speciesName": "Pyrokit",
                  "elementType": "FIRE",
                  "description": "An agile ember fox.",
                  "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                  "level": 6,
                  "threshold": 1,
                  "maxHp": 140,
                  "attack": 38,
                  "speed": 35,
                  "abilities": [
                    {
                      "id": "${TestHistoryFixtures.EMBER_CLAW_ID}",
                      "code": "ember-claw",
                      "name": "Ember Claw",
                      "type": "FIRE",
                      "power": 45,
                      "accuracy": 100,
                      "description": "Fiery claw slash."
                    }
                  ]
                },
                "consequences": {
                  "operationId": "$operationId",
                  "encounterId": "$encounterId",
                  "playerId": "$playerId",
                  "outcome": "VICTORY",
                  "acquisitionOutcome": "ACQUIRED",
                  "acquiredMonster": {
                    "id": "$acquiredMonsterId",
                    "playerId": "$playerId",
                    "speciesId": "${TestHistoryFixtures.PYROKIT_SPECIES_ID}",
                    "speciesCode": "pyrokit",
                    "speciesName": "Pyrokit",
                    "elementType": "FIRE",
                    "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                    "level": 6,
                    "currentHp": 35,
                    "maxHp": 140,
                    "attack": 38,
                    "speed": 35,
                    "status": "AVAILABLE",
                    "inTeam": false,
                    "teamSlotPosition": null,
                    "abilities": [],
                    "acquiredAt": "2026-12-12T10:00:04Z",
                    "updatedAt": "2026-12-12T10:00:04Z"
                  },
                  "upgradedMonster": null,
                  "duplicateSpeciesId": null,
                  "lostMonsterIds": [],
                  "knockedDownMonsters": [],
                  "updatedTeamMonsters": []
                }
              }
            }
        """.trimIndent()

        val parsed = parser.parse(economyPayload)
        assertEquals(eventId, parsed.eventId)
        assertEquals(settlementId, parsed.settlementId)
        assertEquals(encounterId, parsed.encounterId)
        assertEquals(playerId, parsed.playerId)
        assertEquals("2026-12-12T10:00:05Z", parsed.settledAt.toString())
        assertEquals(3_000_000_125L, parsed.rewards.totalCoins)
        assertEquals(walletTransactionId, parsed.rewards.walletTransactionId)
        assertEquals(acquiredMonsterId, parsed.consequences.acquiredMonster?.ownedMonsterId)
    }

    @Test
    fun `parses upgradedMonster previousLevel and zero-reward flight penalty snapshots from economy wire payloads`() {
        val upgradeEventId = UUID.randomUUID()
        val upgradeSettlementId = UUID.randomUUID()
        val upgradeEncounterId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val teamMonsterId = UUID.randomUUID()
        val upgradedId = UUID.randomUUID()
        val walletTransactionId = UUID.randomUUID()

        val upgradedPayload = """
            {
              "eventId": "$upgradeEventId",
              "eventType": "encounter.settlement.completed.v1",
              "eventVersion": 1,
              "occurredAt": "2026-12-12T10:05:05Z",
              "aggregateId": "$upgradeSettlementId",
              "correlationId": "corr-upgrade-wire",
              "causationId": "${UUID.randomUUID()}",
              "payload": {
                "settlementId": "$upgradeSettlementId",
                "encounterId": "$upgradeEncounterId",
                "playerId": "$playerId",
                "completedAt": "2026-12-12T10:05:00Z",
                "outcome": "VICTORY",
                "totalTurns": 4,
                "threshold": 2,
                "reward": {
                  "baseCoins": 180,
                  "duplicateBonusCoins": 0,
                  "totalCoins": 180,
                  "ruleVersion": 1,
                  "walletTransactionId": "$walletTransactionId"
                },
                "teamSnapshot": [
                  {
                    "slotPosition": 1,
                    "ownedMonsterId": "$teamMonsterId",
                    "speciesId": "${TestHistoryFixtures.AQUAFIN_SPECIES_ID}",
                    "speciesCode": "aquafin",
                    "speciesName": "Aquafin",
                    "elementType": "WATER",
                    "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                    "level": 5,
                    "initialHp": 135,
                    "remainingHp": 100,
                    "maxHp": 135,
                    "attack": 32,
                    "speed": 34,
                    "abilities": [
                      {
                        "id": "${TestHistoryFixtures.AQUA_JET_ID}",
                        "code": "aqua-jet",
                        "name": "Aqua Jet",
                        "type": "WATER",
                        "power": 55,
                        "accuracy": 100,
                        "description": "High-speed water strike."
                      }
                    ]
                  }
                ],
                "opponentSnapshot": {
                  "speciesId": "${TestHistoryFixtures.PYROKIT_SPECIES_ID}",
                  "speciesCode": "pyrokit",
                  "speciesName": "Pyrokit",
                  "elementType": "FIRE",
                  "description": "An agile ember fox.",
                  "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                  "level": 6,
                  "threshold": 2,
                  "maxHp": 140,
                  "attack": 38,
                  "speed": 35,
                  "abilities": [
                    {
                      "id": "${TestHistoryFixtures.EMBER_CLAW_ID}",
                      "code": "ember-claw",
                      "name": "Ember Claw",
                      "type": "FIRE",
                      "power": 45,
                      "accuracy": 100,
                      "description": "Fiery claw slash."
                    }
                  ]
                },
                "consequences": {
                  "operationId": "${UUID.randomUUID()}",
                  "encounterId": "$upgradeEncounterId",
                  "playerId": "$playerId",
                  "outcome": "VICTORY",
                  "acquisitionOutcome": "UPGRADED",
                  "acquiredMonster": null,
                  "upgradedMonster": {
                    "id": "$upgradedId",
                    "playerId": "$playerId",
                    "speciesId": "${TestHistoryFixtures.PYROKIT_SPECIES_ID}",
                    "speciesCode": "pyrokit",
                    "speciesName": "Pyrokit",
                    "elementType": "FIRE",
                    "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                    "level": 6,
                    "previousLevel": 3,
                    "currentHp": 120,
                    "maxHp": 140,
                    "attack": 38,
                    "speed": 35,
                    "status": "AVAILABLE",
                    "inTeam": false,
                    "teamSlotPosition": null,
                    "abilities": [],
                    "acquiredAt": "2026-12-12T09:00:00Z",
                    "updatedAt": "2026-12-12T10:05:04Z"
                  },
                  "duplicateSpeciesId": null,
                  "lostMonsterIds": [],
                  "knockedDownMonsters": []
                }
              }
            }
        """.trimIndent()

        val parsedUpgrade = parser.parse(upgradedPayload)
        assertEquals(6, parsedUpgrade.consequences.upgradedMonster?.level)
        assertEquals(3, parsedUpgrade.consequences.upgradedMonster?.previousLevel)
        assertEquals(walletTransactionId, parsedUpgrade.rewards.walletTransactionId)

        val flightEventId = UUID.randomUUID()
        val flightSettlementId = UUID.randomUUID()
        val flightEncounterId = UUID.randomUUID()
        val flightPayload = """
            {
              "eventId": "$flightEventId",
              "eventType": "encounter.settlement.completed.v1",
              "eventVersion": 1,
              "occurredAt": "2026-12-12T10:10:02Z",
              "aggregateId": "$flightSettlementId",
              "correlationId": "corr-flight-wire",
              "causationId": "${UUID.randomUUID()}",
              "payload": {
                "settlementId": "$flightSettlementId",
                "encounterId": "$flightEncounterId",
                "playerId": "$playerId",
                "completedAt": "2026-12-12T10:10:00Z",
                "outcome": "FLIGHT",
                "totalTurns": 1,
                "threshold": 1,
                "reward": {
                  "baseCoins": 0,
                  "duplicateBonusCoins": 0,
                  "totalCoins": 0,
                  "ruleVersion": 1,
                  "walletTransactionId": null
                },
                "teamSnapshot": [
                  {
                    "slotPosition": 1,
                    "ownedMonsterId": "$teamMonsterId",
                    "speciesId": "${TestHistoryFixtures.AQUAFIN_SPECIES_ID}",
                    "speciesCode": "aquafin",
                    "speciesName": "Aquafin",
                    "elementType": "WATER",
                    "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                    "level": 5,
                    "initialHp": 135,
                    "remainingHp": 0,
                    "maxHp": 135,
                    "attack": 32,
                    "speed": 34,
                    "abilities": [
                      {
                        "id": "${TestHistoryFixtures.AQUA_JET_ID}",
                        "code": "aqua-jet",
                        "name": "Aqua Jet",
                        "type": "WATER",
                        "power": 55,
                        "accuracy": 100,
                        "description": "High-speed water strike."
                      }
                    ]
                  }
                ],
                "opponentSnapshot": {
                  "speciesId": "${TestHistoryFixtures.PYROKIT_SPECIES_ID}",
                  "speciesCode": "pyrokit",
                  "speciesName": "Pyrokit",
                  "elementType": "FIRE",
                  "description": "An agile ember fox.",
                  "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                  "level": 6,
                  "threshold": 1,
                  "maxHp": 140,
                  "attack": 38,
                  "speed": 35,
                  "abilities": [
                    {
                      "id": "${TestHistoryFixtures.EMBER_CLAW_ID}",
                      "code": "ember-claw",
                      "name": "Ember Claw",
                      "type": "FIRE",
                      "power": 45,
                      "accuracy": 100,
                      "description": "Fiery claw slash."
                    }
                  ]
                },
                "consequences": {
                  "operationId": "${UUID.randomUUID()}",
                  "encounterId": "$flightEncounterId",
                  "playerId": "$playerId",
                  "outcome": "FLIGHT",
                  "acquisitionOutcome": "NONE",
                  "acquiredMonster": null,
                  "upgradedMonster": null,
                  "duplicateSpeciesId": null,
                  "lostMonsterIds": [],
                  "knockedDownMonsters": [
                    {
                      "id": "$teamMonsterId",
                      "playerId": "$playerId",
                      "speciesId": "${TestHistoryFixtures.AQUAFIN_SPECIES_ID}",
                      "speciesCode": "aquafin",
                      "speciesName": "Aquafin",
                      "elementType": "WATER",
                      "imageUrl": "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                      "level": 5,
                      "currentHp": 0,
                      "maxHp": 135,
                      "attack": 32,
                      "speed": 34,
                      "status": "KNOCKED_DOWN",
                      "inTeam": true,
                      "teamSlotPosition": 1,
                      "abilities": [],
                      "acquiredAt": "2026-12-12T09:00:00Z",
                      "updatedAt": "2026-12-12T10:10:02Z"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsedFlight = parser.parse(flightPayload)
        assertEquals(0L, parsedFlight.rewards.totalCoins)
        assertEquals(null, parsedFlight.rewards.walletTransactionId)
        assertEquals(0, parsedFlight.team.single().remainingHp)
        assertEquals(0, parsedFlight.consequences.knockedDownMonsters.single().currentHp)
    }

    @Test
    fun `rejects malformed JSON unsupported eventVersion wrong eventType mismatched aggregateId and invalid payloads`() {
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse("{not-valid-json")
        }

        val valid = TestHistoryFixtures.victoryAcquiredCommand()
        val wrongVersionJson = TestHistoryFixtures.toSettlementEventJson(valid.copy(eventVersion = 2))
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse(wrongVersionJson)
        }

        val wrongTypeJson = TestHistoryFixtures.toSettlementEventJson(valid.copy(eventType = "encounter.completed.v1"))
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse(wrongTypeJson)
        }

        val mismatchedAggregateJson = TestHistoryFixtures.toSettlementEventJson(
            command = valid,
            extraEnvelopeFields = mapOf("aggregateId" to UUID.randomUUID().toString()),
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse(mismatchedAggregateJson)
        }

        val encounterIdAsAggregateJson = TestHistoryFixtures.toSettlementEventJson(
            command = valid,
            extraEnvelopeFields = mapOf("aggregateId" to valid.encounterId.toString()),
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse(encounterIdAsAggregateJson)
        }

        val unknownLostIdJson = TestHistoryFixtures.toSettlementEventJson(
            command = TestHistoryFixtures.defeatCommand(),
            extraPayloadFields = mapOf(
                "consequences" to mapOf(
                    "acquisitionOutcome" to "NONE",
                    "lostMonsterIds" to listOf(UUID.randomUUID().toString()),
                    "knockedDownMonsters" to emptyList<Any>(),
                ),
            ),
        )
        assertThrows(InvalidIntegrationEventException::class.java) {
            parser.parse(unknownLostIdJson)
        }
    }
}
