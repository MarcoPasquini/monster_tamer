package it.uni.monstertamer.catalog

import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.catalog.application.port.outbound.AbilityRepository
import it.uni.monstertamer.catalog.application.port.outbound.SpeciesRepository
import it.uni.monstertamer.catalog.application.port.outbound.TypeEffectivenessRepository
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

@QuarkusTest
@TestProfile(CatalogTestProfile::class)
class CatalogPersistenceTest {
    @Inject
    lateinit var speciesRepository: SpeciesRepository

    @Inject
    lateinit var abilityRepository: AbilityRepository

    @Inject
    lateinit var typeEffectivenessRepository: TypeEffectivenessRepository

    @Inject
    lateinit var entityManager: EntityManager

    @Test
    fun `flyway seeds complete species abilities and effectiveness matrix`() {
        val species = speciesRepository.findAll()
        assertEquals(12, species.size)
        assertEquals(ElementType.entries.toSet(), species.map { it.type }.toSet())
        species.forEach { entry ->
            assertTrue(entry.abilities.size == 4, "Expected 4 abilities for ${entry.code}")
            assertEquals("species/${entry.code}.svg", entry.imageKey)
            assertEquals("species/${entry.code}.ascii.v1.json", entry.asciiArtKey)
        }

        val abilities = abilityRepository.findAll()
        assertEquals(21, abilities.size)
        assertEquals(ElementType.entries.toSet(), abilities.map { it.type }.toSet())

        val matrix = typeEffectivenessRepository.loadMatrix()
        assertEquals(49, matrix.allEntries().size)
        assertEquals(2.0, matrix.multiplier(ElementType.FIRE, ElementType.GRASS))
        assertEquals(0.5, matrix.multiplier(ElementType.FIRE, ElementType.WATER))
        assertEquals(0.5, matrix.multiplier(ElementType.NORMAL, ElementType.EARTH))
    }

    @Test
    fun `every seeded species base stats scale deterministically with shared monster-stats policy`() {
        val species = speciesRepository.findAll()
        species.forEach { entry ->
            val baseStats = BaseStats(
                hp = entry.baseStats.hp,
                attack = entry.baseStats.attack,
                speed = entry.baseStats.speed,
            )
            val level1 = MonsterStatScalingPolicy.scale(baseStats, 1)
            val level10 = MonsterStatScalingPolicy.scale(baseStats, 10)
            val level100 = MonsterStatScalingPolicy.scale(baseStats, 100)

            assertEquals(baseStats.hp, level1.maxHp)
            assertEquals(baseStats.attack, level1.attack)
            assertEquals(baseStats.speed, level1.speed)
            assertTrue(level10.maxHp > level1.maxHp && level100.maxHp > level10.maxHp)
            assertTrue(level10.attack > level1.attack && level100.attack > level10.attack)
            assertTrue(level10.speed > level1.speed && level100.speed > level10.speed)
        }
    }

    @Test
    fun `postgresql constraints enforce image keys positive stats unique codes and multipliers`() {
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.monster_species
                (id, code, name, element_type, description, image_key, ascii_art_key, base_hp, base_attack, base_speed)
            VALUES
                ('${UUID.randomUUID()}', 'bad-image', 'Bad Image', 'FIRE', 'Desc', 'https://evil.test/a.png', 'species/bad-image.ascii.v1.json', 50, 10, 10)
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.monster_species
                (id, code, name, element_type, description, image_key, ascii_art_key, base_hp, base_attack, base_speed)
            VALUES
                ('${UUID.randomUUID()}', 'leading-slash', 'Leading Slash', 'FIRE', 'Desc', '/species/pyrokit.svg', 'species/leading-slash.ascii.v1.json', 50, 10, 10)
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.monster_species
                (id, code, name, element_type, description, image_key, ascii_art_key, base_hp, base_attack, base_speed)
            VALUES
                ('${UUID.randomUUID()}', 'bad-ascii', 'Bad ASCII', 'FIRE', 'Desc', 'species/bad-ascii.svg', 'species/bad-ascii.json', 50, 10, 10)
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.monster_species
                (id, code, name, element_type, description, image_key, ascii_art_key, base_hp, base_attack, base_speed)
            VALUES
                ('${UUID.randomUUID()}', 'zero-hp', 'Zero HP', 'FIRE', 'Desc', 'species/pyrokit.svg', 'species/zero-hp.ascii.v1.json', 0, 10, 10)
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.monster_species
                (id, code, name, element_type, description, image_key, ascii_art_key, base_hp, base_attack, base_speed)
            VALUES
                ('${UUID.randomUUID()}', 'pyrokit', 'Duplicate Code', 'FIRE', 'Desc', 'species/pyrokit.svg', 'species/duplicate-code.ascii.v1.json', 80, 10, 10)
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.abilities
                (id, code, name, element_type, power, accuracy, description)
            VALUES
                ('${UUID.randomUUID()}', 'bad-acc', 'Bad Acc', 'FIRE', 40, 101, 'Too accurate')
            """.trimIndent(),
        )
        assertConstraintFailure(
            """
            INSERT INTO monster_catalog.type_effectiveness (attacking_type, defending_type, multiplier)
            VALUES ('FIRE', 'NORMAL', 3.00)
            """.trimIndent(),
        )
    }

    private fun assertConstraintFailure(sql: String) {
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                entityManager.createNativeQuery(sql).executeUpdate()
                entityManager.flush()
            }
        }
    }
}
