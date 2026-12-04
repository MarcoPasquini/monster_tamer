package it.uni.monstertamer.stats

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MonsterStatScalingPolicyTest {
    @Test
    fun `level 1 matches species base stats exactly`() {
        val base = BaseStats(hp = 95, attack = 26, speed = 24)
        val scaled = MonsterStatScalingPolicy.scale(base, 1)

        assertEquals(ScaledStats(level = 1, maxHp = 95, attack = 26, speed = 24), scaled)
    }

    @Test
    fun `scaling produces exact deterministic reference values`() {
        val base = BaseStats(hp = 100, attack = 22, speed = 20)

        assertEquals(ScaledStats(level = 2, maxHp = 119, attack = 26, speed = 24), MonsterStatScalingPolicy.scale(base, 2))
        assertEquals(ScaledStats(level = 5, maxHp = 176, attack = 38, speed = 36), MonsterStatScalingPolicy.scale(base, 5))
        assertEquals(ScaledStats(level = 10, maxHp = 271, attack = 59, speed = 56), MonsterStatScalingPolicy.scale(base, 10))
        assertEquals(ScaledStats(level = 50, maxHp = 1031, attack = 227, speed = 216), MonsterStatScalingPolicy.scale(base, 50))
        assertEquals(ScaledStats(level = 100, maxHp = 1981, attack = 437, speed = 416), MonsterStatScalingPolicy.scale(base, 100))
    }

    @Test
    fun `scaling is strictly monotonic across all valid levels even for minimal base stats`() {
        val archetypes = listOf(
            BaseStats(hp = 1, attack = 1, speed = 1),
            BaseStats(hp = 88, attack = 25, speed = 30),
            BaseStats(hp = 140, attack = 28, speed = 12),
        )

        archetypes.forEach { base ->
            var previous = MonsterStatScalingPolicy.scale(base, MonsterStatScalingPolicy.MIN_LEVEL)
            for (level in (MonsterStatScalingPolicy.MIN_LEVEL + 1)..MonsterStatScalingPolicy.MAX_LEVEL) {
                val current = MonsterStatScalingPolicy.scale(base, level)
                assertTrue(current.maxHp > previous.maxHp)
                assertTrue(current.attack > previous.attack)
                assertTrue(current.speed > previous.speed)
                previous = current
            }
        }
    }

    @Test
    fun `scaling is deterministic across repeated calls and policy reference`() {
        val policy: StatScalingPolicy = MonsterStatScalingPolicy
        val base = BaseStats(hp = 115, attack = 30, speed = 16)

        val first = policy.scale(base, 17)
        val second = MonsterStatScalingPolicy.scale(base, 17)
        assertEquals(first, second)
    }

    @Test
    fun `invalid levels and non-positive base stats are rejected`() {
        val base = BaseStats(hp = 100, attack = 20, speed = 20)

        assertThrows(IllegalArgumentException::class.java) { MonsterStatScalingPolicy.scale(base, 0) }
        assertThrows(IllegalArgumentException::class.java) { MonsterStatScalingPolicy.scale(base, -5) }
        assertThrows(IllegalArgumentException::class.java) { MonsterStatScalingPolicy.scale(base, 101) }

        assertThrows(IllegalArgumentException::class.java) { BaseStats(hp = 0, attack = 20, speed = 20) }
        assertThrows(IllegalArgumentException::class.java) { BaseStats(hp = 100, attack = 0, speed = 20) }
        assertThrows(IllegalArgumentException::class.java) { BaseStats(hp = 100, attack = 20, speed = -1) }
    }
}
