package it.uni.monstertamer.encounter.domain.policy

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.CombatSide
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.ArrayDeque
import java.util.UUID

class DeterministicQueueRandom(values: List<Int>) : DomainRandomSource {
    private val queue = ArrayDeque(values)

    override fun nextInt(bound: Int): Int {
        require(bound > 0)
        val raw = if (queue.isEmpty()) 0 else queue.removeFirst()
        return ((raw % bound) + bound) % bound
    }

    override fun nextIntInclusive(minInclusive: Int, maxInclusive: Int): Int {
        val raw = if (queue.isEmpty()) minInclusive else queue.removeFirst()
        return raw.coerceIn(minInclusive, maxInclusive)
    }
}

object TestCombatFixtures {
    fun fullTypeEffectiveness(): TypeEffectivenessLookup {
        val entries = LinkedHashMap<Pair<ElementType, ElementType>, Int>()
        for (atk in ElementType.entries) {
            for (def in ElementType.entries) {
                entries[atk to def] = TypeEffectivenessLookup.NEUTRAL_BP
            }
        }
        entries[ElementType.FIRE to ElementType.GRASS] = TypeEffectivenessLookup.SUPER_EFFECTIVE_BP
        entries[ElementType.FIRE to ElementType.WATER] = TypeEffectivenessLookup.NOT_VERY_EFFECTIVE_BP
        entries[ElementType.WATER to ElementType.FIRE] = TypeEffectivenessLookup.SUPER_EFFECTIVE_BP
        entries[ElementType.GRASS to ElementType.WATER] = TypeEffectivenessLookup.SUPER_EFFECTIVE_BP
        entries[ElementType.GRASS to ElementType.FIRE] = TypeEffectivenessLookup.NOT_VERY_EFFECTIVE_BP
        return TypeEffectivenessLookup(entries)
    }

    fun ability(
        code: String = "ember-claw",
        type: ElementType = ElementType.FIRE,
        power: Int = 50,
        accuracy: Int = 100,
    ): AbilitySnapshot = AbilitySnapshot(
        id = UUID.nameUUIDFromBytes(code.toByteArray()),
        code = code,
        name = code.replace('-', ' '),
        type = type,
        power = power,
        accuracy = accuracy,
        description = "Test ability $code",
    )

    fun species(
        code: String,
        type: ElementType,
        hp: Int = 100,
        attack: Int = 25,
        speed: Int = 20,
        abilities: List<AbilitySnapshot> = listOf(ability("$code-primary", type)),
    ): SpeciesCatalogSnapshot = SpeciesCatalogSnapshot(
        id = UUID.nameUUIDFromBytes("species-$code".toByteArray()),
        code = code,
        name = code.replaceFirstChar { it.uppercase() },
        type = type,
        description = "Species $code",
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/$code.svg",
        baseStats = BaseStats(hp = hp, attack = attack, speed = speed),
        abilities = abilities,
    )
}

class EncounterDomainPoliciesTest {
    @Test
    fun `harmonic mean rounds half up and clamps opponent level to 1_100`() {
        assertEquals(5, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(5)))
        assertEquals(1, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(1, 1, 2)))
        assertEquals(2, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(2, 3)))
        assertEquals(3, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(2, 4)))
        // H(2, 6) = 2 / (1/2 + 1/6) = 2 / (4/6) = 3
        assertEquals(3, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(2, 6)))
        // H(3, 6) = 2 / (1/3 + 1/6) = 4
        assertEquals(4, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(3, 6)))
        // Exact half: H(1, 3) = 2 / (4/3) = 1.5 -> HALF_UP = 2
        assertEquals(2, OpponentLevelPolicy.harmonicMeanHalfUp(listOf(1, 3)))

        assertEquals(1, OpponentLevelPolicy.calculateOpponentLevel(listOf(1, 1), -5))
        assertEquals(100, OpponentLevelPolicy.calculateOpponentLevel(listOf(99, 100), 2))
        assertEquals("2,5,8", OpponentLevelPolicy.teamLevelsFingerprint(listOf(8, 2, 5)))
        assertEquals(
            OpponentLevelPolicy.teamLevelsFingerprint(listOf(2, 5)),
            OpponentLevelPolicy.teamLevelsFingerprint(listOf(5, 2)),
        )
    }

    @Test
    fun `opponent level policy rejects empty or out-of-bounds teams`() {
        assertThrows(DomainValidationException::class.java) {
            OpponentLevelPolicy.harmonicMeanHalfUp(emptyList())
        }
        assertThrows(DomainValidationException::class.java) {
            OpponentLevelPolicy.harmonicMeanHalfUp(listOf(1, 2, 3, 4))
        }
        assertThrows(DomainValidationException::class.java) {
            OpponentLevelPolicy.harmonicMeanHalfUp(listOf(0))
        }
        assertThrows(DomainValidationException::class.java) {
            OpponentLevelPolicy.harmonicMeanHalfUp(listOf(101))
        }
    }

    @Test
    fun `opponent selection scales stats identically to shared MonsterStatScalingPolicy`() {
        val pyrokit = TestCombatFixtures.species("pyrokit", ElementType.FIRE, hp = 95, attack = 26, speed = 24)
        val aquafin = TestCombatFixtures.species("aquafin", ElementType.WATER, hp = 105, attack = 22, speed = 23)
        val selected = OpponentSelectionPolicy.selectSpecies(
            availableSpecies = listOf(pyrokit, aquafin),
            randomSource = DeterministicQueueRandom(listOf(0)),
        )
        assertEquals("aquafin", selected.code)

        val snapshot = OpponentSelectionPolicy.buildOpponentSnapshot(
            species = pyrokit,
            teamLevels = listOf(4, 4),
            threshold = 2,
        )
        val expectedScaled = MonsterStatScalingPolicy.scale(pyrokit.baseStats, 6)
        assertEquals(6, snapshot.level)
        assertEquals(2, snapshot.threshold)
        assertEquals(expectedScaled.maxHp, snapshot.maxHp)
        assertEquals(expectedScaled.attack, snapshot.attack)
        assertEquals(expectedScaled.speed, snapshot.speed)
    }

    @Test
    fun `damage calculator applies accuracy, type effectiveness, and STAB deterministically`() {
        val matrix = TestCombatFixtures.fullTypeEffectiveness()
        val fireMove = TestCombatFixtures.ability("flame-burst", ElementType.FIRE, power = 60, accuracy = 90)
        val normalMove = TestCombatFixtures.ability("tackle", ElementType.NORMAL, power = 60, accuracy = 100)

        // Miss when roll > accuracy (95 > 90)
        val missed = DamageCalculator.calculate(
            attackerAttack = 30,
            attackerType = ElementType.FIRE,
            defenderType = ElementType.GRASS,
            ability = fireMove,
            typeEffectiveness = matrix,
            randomSource = DeterministicQueueRandom(listOf(95)),
        )
        assertFalse(missed.hit)
        assertEquals(0, missed.damage)

        // Super effective (2.0x) + STAB (1.25x): (30 * 60 * 200 * 125) / (50 * 100 * 100) = 90
        val superStabHit = DamageCalculator.calculate(
            attackerAttack = 30,
            attackerType = ElementType.FIRE,
            defenderType = ElementType.GRASS,
            ability = fireMove,
            typeEffectiveness = matrix,
            randomSource = DeterministicQueueRandom(listOf(90)),
        )
        assertTrue(superStabHit.hit)
        assertTrue(superStabHit.stabApplied)
        assertEquals(2.0, superStabHit.effectivenessMultiplier)
        assertEquals(90, superStabHit.damage)

        // Neutral (1.0x) without STAB: (30 * 60 * 100 * 100) / 500000 = 36
        val neutralNonStab = DamageCalculator.calculate(
            attackerAttack = 30,
            attackerType = ElementType.FIRE,
            defenderType = ElementType.GRASS,
            ability = normalMove,
            typeEffectiveness = matrix,
            randomSource = DeterministicQueueRandom(listOf(100)),
        )
        assertTrue(neutralNonStab.hit)
        assertFalse(neutralNonStab.stabApplied)
        assertEquals(36, neutralNonStab.damage)

        // Minimum 1 damage floor on very low attack/power
        val tinyMove = TestCombatFixtures.ability("spark", ElementType.FIRE, power = 1, accuracy = 100)
        val floorHit = DamageCalculator.calculate(
            attackerAttack = 1,
            attackerType = ElementType.WATER,
            defenderType = ElementType.WATER,
            ability = tinyMove,
            typeEffectiveness = matrix,
            randomSource = DeterministicQueueRandom(listOf(1)),
        )
        assertEquals(1, floorHit.damage)
    }

    @Test
    fun `turn order favors higher speed and resolves ties for player`() {
        assertEquals(CombatSide.PLAYER, TurnOrderPolicy.determineFirstActor(playerSpeed = 25, opponentSpeed = 20))
        assertEquals(CombatSide.PLAYER, TurnOrderPolicy.determineFirstActor(playerSpeed = 20, opponentSpeed = 20))
        assertEquals(CombatSide.OPPONENT, TurnOrderPolicy.determineFirstActor(playerSpeed = 19, opponentSpeed = 20))
    }

    @Test
    fun `flight penalty triggers up to 58 percent and picks from living team monsters`() {
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()

        val triggered = FlightPenaltyPolicy.resolve(
            orderedLivingTeamMonsterIds = listOf(m1, m2),
            penaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(58, 1)),
        )
        assertTrue(triggered.penaltyTriggered)
        assertEquals(m2, triggered.flightPenaltyMonsterId)

        val safe = FlightPenaltyPolicy.resolve(
            orderedLivingTeamMonsterIds = listOf(m1, m2),
            penaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(59)),
        )
        assertFalse(safe.penaltyTriggered)
        assertNull(safe.flightPenaltyMonsterId)
    }
}
