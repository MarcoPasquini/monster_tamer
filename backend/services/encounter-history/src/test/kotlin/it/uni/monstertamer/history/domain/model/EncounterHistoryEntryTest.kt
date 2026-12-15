package it.uni.monstertamer.history.domain.model

import it.uni.monstertamer.history.TestHistoryFixtures
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class EncounterHistoryEntryTest {
    @Test
    fun `records valid victory defeat and flight history entries with sorted team slots and ownership checks`() {
        val playerId = UUID.randomUUID()
        val otherPlayerId = UUID.randomUUID()

        val victoryCmd = TestHistoryFixtures.victoryAcquiredCommand(playerId = playerId)
        val reversedTeamCmd = victoryCmd.copy(team = victoryCmd.team.reversed())
        val victoryEntry = TestHistoryFixtures.entryFrom(reversedTeamCmd)
        assertEquals(listOf(1, 2), victoryEntry.team.map { it.slotPosition })
        assertTrue(victoryEntry.isOwnedBy(playerId))
        assertFalse(victoryEntry.isOwnedBy(otherPlayerId))

        val duplicateEntry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.victoryDuplicateBonusCommand(playerId = playerId))
        assertEquals(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE, duplicateEntry.consequences.acquisitionOutcome)
        assertEquals(175L, duplicateEntry.rewards.totalCoins)

        val upgradedEntry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.victoryUpgradedCommand(playerId = playerId))
        assertEquals(AcquisitionOutcome.UPGRADED, upgradedEntry.consequences.acquisitionOutcome)
        assertEquals(5, upgradedEntry.consequences.upgradedMonster?.previousLevel)

        val defeatEntry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.defeatCommand(playerId = playerId))
        assertEquals(EncounterOutcome.DEFEAT, defeatEntry.outcome)
        assertEquals(1, defeatEntry.consequences.lostMonsters.size)
        assertEquals(1, defeatEntry.consequences.knockedDownMonsters.size)

        val flightEntry = TestHistoryFixtures.entryFrom(TestHistoryFixtures.flightCommand(playerId = playerId, withKnockdownPenalty = false))
        assertEquals(EncounterOutcome.FLIGHT, flightEntry.outcome)
        assertEquals(0L, flightEntry.rewards.totalCoins)
        assertTrue(flightEntry.consequences.knockedDownMonsters.isEmpty())

        val bigReward = RewardSummary(
            totalCoins = 4_500_000_000L,
            baseCoins = 3_000_000_000L,
            duplicateBonusCoins = 1_500_000_000L,
            walletTransactionId = UUID.randomUUID(),
        )
        assertEquals(4_500_000_000L, bigReward.totalCoins)
    }

    @Test
    fun `rejects non-victory outcomes carrying coin rewards or monster acquisitions`() {
        val flightCmd = TestHistoryFixtures.flightCommand()
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(
                flightCmd.copy(rewards = RewardSummary(totalCoins = 50, baseCoins = 50, duplicateBonusCoins = 0)),
            )
        }

        val defeatCmd = TestHistoryFixtures.defeatCommand()
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(
                defeatCmd.copy(
                    consequences = ConsequenceSummary(
                        acquisitionOutcome = AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE,
                        duplicateSpeciesId = TestHistoryFixtures.POLVE_SPECIES_ID,
                    ),
                ),
            )
        }
    }

    @Test
    fun `rejects inconsistent rewards acquisition outcomes team slots and monster consequences`() {
        assertThrows(DomainValidationException::class.java) {
            RewardSummary(totalCoins = 200L, baseCoins = 100L, duplicateBonusCoins = 50L)
        }
        assertThrows(DomainValidationException::class.java) {
            RewardSummary(totalCoins = Long.MAX_VALUE, baseCoins = Long.MAX_VALUE, duplicateBonusCoins = 1L)
        }

        assertThrows(DomainValidationException::class.java) {
            ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.ACQUIRED,
                acquiredMonster = null,
            )
        }

        assertThrows(DomainValidationException::class.java) {
            SettledMonsterSnapshot(
                ownedMonsterId = UUID.randomUUID(),
                speciesId = TestHistoryFixtures.POLVE_SPECIES_ID,
                speciesCode = "polve",
                speciesName = "Polve",
                elementType = ElementType.FIRE,
                imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/polve.png",
                level = 5,
                currentHp = 10,
                maxHp = 100,
                attack = 30,
                speed = 25,
                status = MonsterStatus.KNOCKED_DOWN,
            )
        }

        val baseVictory = TestHistoryFixtures.victoryAcquiredCommand()
        // Duplicate bonus coins disallowed when acquisitionOutcome is ACQUIRED
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(
                baseVictory.copy(
                    rewards = RewardSummary(totalCoins = 150, baseCoins = 100, duplicateBonusCoins = 50),
                ),
            )
        }

        // Lost monster not belonging to the encounter team is rejected
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(
                baseVictory.copy(
                    consequences = baseVictory.consequences.copy(
                        lostMonsters = listOf(
                            LostMonsterSnapshot(
                                ownedMonsterId = UUID.randomUUID(),
                                speciesId = TestHistoryFixtures.MARGOSTA_SPECIES_ID,
                                speciesCode = "margosta",
                                speciesName = "Margosta",
                                elementType = ElementType.WATER,
                                imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
                                level = 5,
                            ),
                        ),
                    ),
                ),
            )
        }

        // Same monster cannot be both lost and knocked down
        val m1 = baseVictory.team.first().ownedMonsterId
        assertThrows(DomainValidationException::class.java) {
            ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.NONE,
                lostMonsters = listOf(
                    LostMonsterSnapshot(
                        ownedMonsterId = m1,
                        speciesId = TestHistoryFixtures.MARGOSTA_SPECIES_ID,
                        speciesCode = "margosta",
                        speciesName = "Margosta",
                        elementType = ElementType.WATER,
                        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
                        level = 5,
                    ),
                ),
                knockedDownMonsters = listOf(
                    SettledMonsterSnapshot(
                        ownedMonsterId = m1,
                        speciesId = TestHistoryFixtures.MARGOSTA_SPECIES_ID,
                        speciesCode = "margosta",
                        speciesName = "Margosta",
                        elementType = ElementType.WATER,
                        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
                        level = 5,
                        currentHp = 0,
                        maxHp = 135,
                        attack = 32,
                        speed = 34,
                        status = MonsterStatus.KNOCKED_DOWN,
                    ),
                ),
            )
        }

        // Empty team or threshold mismatch is rejected
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(baseVictory.copy(team = emptyList()))
        }
        assertThrows(DomainValidationException::class.java) {
            TestHistoryFixtures.entryFrom(baseVictory.copy(threshold = baseVictory.opponent.threshold + 1))
        }
    }
}
