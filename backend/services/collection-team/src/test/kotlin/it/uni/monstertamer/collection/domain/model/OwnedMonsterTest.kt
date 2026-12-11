package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.policy.MonsterStatCalculator
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class OwnedMonsterTest {
    private val playerId = UUID.fromString("11111111-1111-4111-8111-000000000001")
    private val pyrokit = SpeciesCatalogEntry(
        id = UUID.fromString("51111111-1111-4111-8111-000000000001"),
        code = "pyrokit",
        name = "Pyrokit",
        type = ElementType.FIRE,
        description = "An agile ember fox.",
        imageUrl = "http://localhost:8081/api/v1/catalog/assets/species/pyrokit.svg",
        baseStats = BaseStats(hp = 95, attack = 26, speed = 24),
        abilities = listOf(
            SpeciesAbility(
                id = UUID.fromString("a1111111-1111-4111-8111-000000000001"),
                code = "ember-claw",
                name = "Ember Claw",
                type = ElementType.FIRE,
                power = 45,
                accuracy = 100,
                description = "Slashes with blazing claws.",
            ),
        ),
    )
    private val t0 = Instant.parse("2026-12-04T12:00:00Z")

    @Test
    fun `starter is created at level 1 with full HP matching monster-stats`() {
        val monster = OwnedMonster.createStarter(UUID.randomUUID(), playerId, pyrokit, t0)
        assertEquals(1, monster.level)
        assertEquals(95, monster.currentHp)
        assertEquals(MonsterStatus.AVAILABLE, monster.status)
        assertTrue(monster.isEligibleForTeam())

        val scaled = monster.scaledStats(pyrokit.baseStats)
        assertEquals(MonsterStatScalingPolicy.scale(pyrokit.baseStats, 1), scaled)
    }

    @Test
    fun `captured monster starts at opponent level with 25 percent maxHp`() {
        val level5Scaled = MonsterStatScalingPolicy.scale(pyrokit.baseStats, 5)
        val expectedCaptureHp = (level5Scaled.maxHp * 25) / 100

        val captured = OwnedMonster.createCaptured(UUID.randomUUID(), playerId, pyrokit, 5, t0)
        assertEquals(5, captured.level)
        assertEquals(expectedCaptureHp, captured.currentHp)
        assertEquals(MonsterStatus.AVAILABLE, captured.status)
        assertTrue(captured.currentHp in 1..level5Scaled.maxHp)
    }

    @Test
    fun `healing restores injured and knocked-down monsters up to maxHp and rejects full HP`() {
        val injured = OwnedMonster.createStarter(UUID.randomUUID(), playerId, pyrokit, t0)
            .applyBattleRemainingHp(40, pyrokit.baseStats, t0)

        val partialHeal = injured.heal(30, pyrokit.baseStats, t0.plusSeconds(10))
        assertEquals(70, partialHeal.monster.currentHp)
        assertEquals(30, partialHeal.healedAmount)
        assertEquals(95, partialHeal.maxHp)
        assertEquals(MonsterStatus.AVAILABLE, partialHeal.monster.status)

        val maxIntHeal = injured.heal(Int.MAX_VALUE, pyrokit.baseStats, t0.plusSeconds(15))
        assertEquals(95, maxIntHeal.monster.currentHp)
        assertEquals(55, maxIntHeal.healedAmount)
        assertEquals(95, maxIntHeal.maxHp)

        val cappedHeal = partialHeal.monster.heal(50, pyrokit.baseStats, t0.plusSeconds(20))
        assertEquals(95, cappedHeal.monster.currentHp)
        assertEquals(25, cappedHeal.healedAmount)

        val fullHpError = assertThrows(DomainRuleException::class.java) {
            cappedHeal.monster.heal(10, pyrokit.baseStats, t0.plusSeconds(30))
        }
        assertEquals("MONSTER_ALREADY_FULL_HP", fullHpError.code)

        // Healing a knocked-down monster (0 HP) restores HP and transitions status back to AVAILABLE
        val knockedDown = injured.knockDown(t0)
        assertEquals(0, knockedDown.currentHp)
        assertEquals(MonsterStatus.KNOCKED_DOWN, knockedDown.status)
        assertFalse(knockedDown.isEligibleForTeam())

        val revivedPartial = knockedDown.heal(25, pyrokit.baseStats, t0.plusSeconds(60))
        assertEquals(25, revivedPartial.monster.currentHp)
        assertEquals(25, revivedPartial.healedAmount)
        assertEquals(MonsterStatus.AVAILABLE, revivedPartial.monster.status)
        assertTrue(revivedPartial.monster.isEligibleForTeam())

        val revivedCapped = knockedDown.heal(Int.MAX_VALUE, pyrokit.baseStats, t0.plusSeconds(90))
        assertEquals(95, revivedCapped.monster.currentHp)
        assertEquals(95, revivedCapped.healedAmount)
        assertEquals(MonsterStatus.AVAILABLE, revivedCapped.monster.status)

        assertThrows(DomainValidationException::class.java) {
            injured.heal(0, pyrokit.baseStats, t0)
        }
    }

    @Test
    fun `level upgrades scale HP proportionally avoid zero HP and reject knocked down`() {
        val starter = OwnedMonster.createStarter(UUID.randomUUID(), playerId, pyrokit, t0)
        val damaged = starter.applyBattleRemainingHp(50, pyrokit.baseStats, t0)

        val upgraded = damaged.upgradeLevel(pyrokit.baseStats, t0.plusSeconds(5))
        assertEquals(2, upgraded.level)
        assertEquals(59, upgraded.currentHp)
        assertEquals(MonsterStatScalingPolicy.scale(pyrokit.baseStats, 2), upgraded.scaledStats(pyrokit.baseStats))

        val fullHpUpgraded = starter.upgradeLevel(pyrokit.baseStats, t0.plusSeconds(5))
        assertEquals(MonsterStatScalingPolicy.scale(pyrokit.baseStats, 2).maxHp, fullHpUpgraded.currentHp)

        val oneHpUpgraded = starter.applyBattleRemainingHp(1, pyrokit.baseStats, t0)
            .upgradeLevel(pyrokit.baseStats, t0.plusSeconds(5))
        assertEquals(1, oneHpUpgraded.currentHp)

        val knockedDown = starter.knockDown(t0)
        val kdError = assertThrows(DomainRuleException::class.java) {
            knockedDown.upgradeLevel(pyrokit.baseStats, t0.plusSeconds(5))
        }
        assertEquals("MONSTER_KNOCKED_DOWN", kdError.code)

        val encounterUpgraded = upgraded.upgradeToEncounterLevel(7, pyrokit.baseStats, t0.plusSeconds(10))
        assertEquals(7, encounterUpgraded.level)
        assertEquals(107, encounterUpgraded.currentHp)

        val kdEncounterUpgraded = knockedDown.upgradeToEncounterLevel(7, pyrokit.baseStats, t0.plusSeconds(10))
        assertEquals(7, kdEncounterUpgraded.level)
        assertEquals(MonsterStatus.KNOCKED_DOWN, kdEncounterUpgraded.status)
        assertEquals(0, kdEncounterUpgraded.currentHp)

        val maxLevelMonster = starter.copy(level = MonsterStatCalculator.MAX_LEVEL)
        val maxError = assertThrows(DomainRuleException::class.java) {
            maxLevelMonster.upgradeLevel(pyrokit.baseStats, t0)
        }
        assertEquals("MAX_LEVEL_REACHED", maxError.code)
    }

    @Test
    fun `monster invariants reject invalid hp status combinations and battle overflow`() {
        assertThrows(DomainValidationException::class.java) {
            OwnedMonster(
                id = UUID.randomUUID(),
                playerId = playerId,
                speciesId = pyrokit.id,
                level = 1,
                currentHp = 0,
                status = MonsterStatus.AVAILABLE,
                acquiredAt = t0,
                updatedAt = t0,
            )
        }
        assertThrows(DomainValidationException::class.java) {
            OwnedMonster(
                id = UUID.randomUUID(),
                playerId = playerId,
                speciesId = pyrokit.id,
                level = 1,
                currentHp = 10,
                status = MonsterStatus.KNOCKED_DOWN,
                acquiredAt = t0,
                updatedAt = t0,
            )
        }

        val starter = OwnedMonster.createStarter(UUID.randomUUID(), playerId, pyrokit, t0)
        val hpError = assertThrows(DomainRuleException::class.java) {
            starter.applyBattleRemainingHp(999, pyrokit.baseStats, t0)
        }
        assertEquals("INVALID_BATTLE_HP", hpError.code)
    }
}
