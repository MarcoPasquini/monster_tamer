package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class CatalogDomainModelsTest {
    private val sampleAbility = Ability(
        id = UUID.fromString("a1111111-1111-4111-8111-000000000001"),
        code = "tornado-di-fuoco",
        name = "Tornado di fuoco",
        type = ElementType.FIRE,
        power = 20,
        accuracy = 100,
        description = "Scaglia un vortice rovente contro il bersaglio.",
    )

    @Test
    fun `element type parses case-insensitively and rejects unknown values`() {
        assertEquals(ElementType.FIRE, ElementType.parse(" fire "))
        assertEquals(ElementType.ELECTRIC, ElementType.parse("ELECTRIC"))

        val error = assertThrows(DomainValidationException::class.java) {
            ElementType.parse("DRAGON", "attackingType")
        }
        assertEquals("attackingType", error.field)
    }

    @Test
    fun `species stats enforce strictly positive values`() {
        assertThrows(DomainValidationException::class.java) { SpeciesStats(hp = 0, attack = 10, speed = 10) }
        assertThrows(DomainValidationException::class.java) { SpeciesStats(hp = 10, attack = -1, speed = 10) }
        assertThrows(DomainValidationException::class.java) { SpeciesStats(hp = 10, attack = 10, speed = 0) }
    }

    @Test
    fun `ability enforces power accuracy and code constraints`() {
        assertThrows(DomainValidationException::class.java) {
            sampleAbility.copy(power = 0)
        }
        assertThrows(DomainValidationException::class.java) {
            sampleAbility.copy(accuracy = 0)
        }
        assertThrows(DomainValidationException::class.java) {
            sampleAbility.copy(accuracy = 101)
        }
        assertThrows(DomainValidationException::class.java) {
            sampleAbility.copy(code = "BAD CODE")
        }
    }

    @Test
    fun `species enforces logical image key and distinct non-empty abilities`() {
        val validSpecies = MonsterSpecies(
            id = UUID.fromString("51111111-1111-4111-8111-000000000003"),
            code = "polve",
            name = "Polve",
            type = ElementType.FIRE,
            description = "Una volpe fulminea dallo sguardo vispo.",
            imageKey = "species/polve.png",
            baseStats = SpeciesStats(hp = 90, attack = 20, speed = 29),
            abilities = listOf(sampleAbility),
        )
        assertEquals("species/polve.png", validSpecies.imageKey)

        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(imageKey = "https://cdn.example.com/polve.png")
        }
        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(imageKey = "/species/polve.png")
        }
        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(imageKey = "data:image/png;base64,AAAA")
        }
        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(imageKey = "species/../secret.png")
        }
        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(abilities = emptyList())
        }
        assertThrows(DomainValidationException::class.java) {
            validSpecies.copy(abilities = listOf(sampleAbility, sampleAbility))
        }
    }

    @Test
    fun `type effectiveness rejects unsupported multipliers`() {
        assertEquals(2.0, TypeEffectiveness(ElementType.FIRE, ElementType.GRASS, 2.0).multiplier)
        assertThrows(DomainValidationException::class.java) {
            TypeEffectiveness(ElementType.FIRE, ElementType.GRASS, 1.5)
        }
    }
}
