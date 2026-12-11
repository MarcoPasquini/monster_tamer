package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.policy.AcquisitionPolicy
import it.uni.monstertamer.collection.domain.policy.DefeatConsequencePolicy
import it.uni.monstertamer.collection.domain.policy.TeamValidationPolicy
import it.uni.monstertamer.stats.BaseStats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class TeamAndPoliciesTest {
    private val playerId = UUID.fromString("11111111-1111-4111-8111-000000000001")
    private val t0 = Instant.parse("2026-12-04T12:00:00Z")

    private fun monster(
        speciesSuffix: Int,
        level: Int = 1,
        knockedDown: Boolean = false,
    ): OwnedMonster {
        val species = SpeciesCatalogEntry(
            id = UUID.fromString("51111111-1111-4111-8111-00000000000$speciesSuffix"),
            code = "species-$speciesSuffix",
            name = "Species $speciesSuffix",
            type = ElementType.FIRE,
            description = "Test",
            imageUrl = "http://localhost:8081/api/v1/catalog/assets/species/pyrokit.svg",
            baseStats = BaseStats(100, 20, 20),
            abilities = emptyList(),
        )
        val base = OwnedMonster.createStarter(UUID.randomUUID(), playerId, species, t0).copy(level = level)
        return if (knockedDown) base.knockDown(t0) else base
    }

    @Test
    fun `team validation enforces 1 to 3 distinct living owned monsters`() {
        val m1 = monster(1)
        val m2 = monster(2)
        val m3 = monster(3)
        val m4 = monster(4)
        val knocked = monster(5, knockedDown = true)
        val byId = listOf(m1, m2, m3, m4, knocked).associateBy { it.id }

        val valid = TeamValidationPolicy.validateSelection(listOf(m1.id, m2.id, m3.id), byId)
        assertEquals(3, valid.size)

        val emptyErr = assertThrows(DomainRuleException::class.java) {
            TeamValidationPolicy.validateSelection(emptyList(), byId)
        }
        assertEquals(TeamValidationPolicy.ERR_TEAM_EMPTY, emptyErr.code)

        val tooLargeErr = assertThrows(DomainRuleException::class.java) {
            TeamValidationPolicy.validateSelection(listOf(m1.id, m2.id, m3.id, m4.id), byId)
        }
        assertEquals(TeamValidationPolicy.ERR_TEAM_TOO_LARGE, tooLargeErr.code)

        val duplicateErr = assertThrows(DomainRuleException::class.java) {
            TeamValidationPolicy.validateSelection(listOf(m1.id, m1.id), byId)
        }
        assertEquals(TeamValidationPolicy.ERR_TEAM_DUPLICATE_MONSTER, duplicateErr.code)

        val knockedErr = assertThrows(DomainRuleException::class.java) {
            TeamValidationPolicy.validateSelection(listOf(m1.id, knocked.id), byId)
        }
        assertEquals(TeamValidationPolicy.ERR_TEAM_MONSTER_INELIGIBLE, knockedErr.code)

        val missingErr = assertThrows(DomainRuleException::class.java) {
            TeamValidationPolicy.validateSelection(listOf(UUID.randomUUID()), byId)
        }
        assertEquals(TeamValidationPolicy.ERR_TEAM_MONSTER_MISSING, missingErr.code)
    }

    @Test
    fun `team aggregate enforces slot integrity replacement and deletion compaction`() {
        val m1 = monster(1)
        val m2 = monster(2)
        val m3 = monster(3)

        val team = Team.create(UUID.randomUUID(), playerId, listOf(m1.id, m2.id, m3.id), t0)
        assertEquals(listOf(1, 2, 3), team.orderedSlots().map { it.slotPosition })
        assertEquals(2, team.slotOf(m2.id))

        val afterRemoval = team.removeMonsters(setOf(m2.id), t0.plusSeconds(10))
        assertEquals(listOf(1, 2), afterRemoval.orderedSlots().map { it.slotPosition })
        assertEquals(listOf(m1.id, m3.id), afterRemoval.orderedSlots().map { it.ownedMonsterId })

        val replaced = afterRemoval.replaceMonsters(listOf(m3.id), t0.plusSeconds(20))
        assertEquals(listOf(TeamSlot(1, m3.id)), replaced.orderedSlots())

        assertThrows(DomainValidationException::class.java) {
            TeamSlot(4, m1.id)
        }
        assertThrows(DomainValidationException::class.java) {
            Team(
                id = UUID.randomUUID(),
                playerId = playerId,
                version = 0,
                slots = listOf(TeamSlot(1, m1.id), TeamSlot(3, m2.id)),
                createdAt = t0,
                updatedAt = t0,
            )
        }
        assertThrows(DomainValidationException::class.java) {
            Team(
                id = UUID.randomUUID(),
                playerId = playerId,
                version = 0,
                slots = listOf(TeamSlot(1, m1.id), TeamSlot(2, m1.id)),
                createdAt = t0,
                updatedAt = t0,
            )
        }
    }

    @Test
    fun `defeat flight and acquisition policies follow game rules`() {
        assertEquals(DefeatOutcome.PERMANENT_LOSS, DefeatConsequencePolicy.decideOnZeroHp(4))
        assertEquals(DefeatOutcome.KNOCKDOWN, DefeatConsequencePolicy.decideOnZeroHp(3))
        assertEquals(DefeatOutcome.KNOCKDOWN, DefeatConsequencePolicy.decideOnZeroHp(1))
        assertEquals(DefeatOutcome.PERMANENT_LOSS, DefeatConsequencePolicy.decideOnFlightPenalty(4))
        assertEquals(DefeatOutcome.KNOCKDOWN, DefeatConsequencePolicy.decideOnFlightPenalty(3))
        assertEquals(DefeatOutcome.KNOCKDOWN, DefeatConsequencePolicy.decideOnFlightPenalty(1))

        val lvl3 = monster(1, level = 3)
        assertEquals(VictoryAcquisitionDecision.ACQUIRE_NEW, AcquisitionPolicy.decide(null, 3))
        assertEquals(VictoryAcquisitionDecision.UPGRADE_EXISTING, AcquisitionPolicy.decide(lvl3, 4))
        assertEquals(VictoryAcquisitionDecision.DUPLICATE_BONUS_ELIGIBLE, AcquisitionPolicy.decide(lvl3, 3))
        assertEquals(VictoryAcquisitionDecision.DUPLICATE_BONUS_ELIGIBLE, AcquisitionPolicy.decide(lvl3, 2))
    }
}
