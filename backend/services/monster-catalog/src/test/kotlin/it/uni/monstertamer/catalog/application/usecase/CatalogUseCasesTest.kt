package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.exception.AbilityNotFoundException
import it.uni.monstertamer.catalog.application.exception.SpeciesNotFoundException
import it.uni.monstertamer.catalog.application.port.outbound.AbilityRepository
import it.uni.monstertamer.catalog.application.port.outbound.SpeciesRepository
import it.uni.monstertamer.catalog.application.port.outbound.TypeEffectivenessRepository
import it.uni.monstertamer.catalog.application.query.GetAbilityByIdQuery
import it.uni.monstertamer.catalog.application.query.GetSpeciesByIdQuery
import it.uni.monstertamer.catalog.application.query.GetTypeEffectivenessQuery
import it.uni.monstertamer.catalog.application.query.ListAbilitiesQuery
import it.uni.monstertamer.catalog.application.query.ListSpeciesQuery
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.catalog.domain.model.Ability
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.MonsterSpecies
import it.uni.monstertamer.catalog.domain.model.SpeciesStats
import it.uni.monstertamer.catalog.domain.model.TypeEffectiveness
import it.uni.monstertamer.catalog.domain.policy.TypeEffectivenessMatrix
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.UUID

class CatalogUseCasesTest {
    private val emberClaw = Ability(
        id = UUID.fromString("a1111111-1111-4111-8111-000000000001"),
        code = "ember-claw",
        name = "Ember Claw",
        type = ElementType.FIRE,
        power = 45,
        accuracy = 100,
        description = "Blazing claws.",
    )
    private val aquaJet = Ability(
        id = UUID.fromString("a1111111-1111-4111-8111-000000000004"),
        code = "aqua-jet",
        name = "Aqua Jet",
        type = ElementType.WATER,
        power = 45,
        accuracy = 100,
        description = "Pressurized water strike.",
    )
    private val pyrokit = MonsterSpecies(
        id = UUID.fromString("51111111-1111-4111-8111-000000000001"),
        code = "pyrokit",
        name = "Pyrokit",
        type = ElementType.FIRE,
        description = "Ember fox.",
        imageKey = "species/pyrokit.svg",
        asciiArtKey = "species/pyrokit.ascii.v1.json",
        baseStats = SpeciesStats(hp = 95, attack = 26, speed = 24),
        abilities = listOf(emberClaw),
    )
    private val aquafin = MonsterSpecies(
        id = UUID.fromString("51111111-1111-4111-8111-000000000003"),
        code = "aquafin",
        name = "Aquafin",
        type = ElementType.WATER,
        description = "Tide otter.",
        imageKey = "species/aquafin.svg",
        asciiArtKey = "species/aquafin.ascii.v1.json",
        baseStats = SpeciesStats(hp = 105, attack = 22, speed = 23),
        abilities = listOf(aquaJet),
    )

    private val fakeSpeciesRepo = object : SpeciesRepository {
        private val items = listOf(aquafin, pyrokit)
        override fun findAll(typeFilter: ElementType?, nameQuery: String?): List<MonsterSpecies> = items.filter {
            (typeFilter == null || it.type == typeFilter) &&
                (nameQuery == null || it.name.contains(nameQuery, ignoreCase = true) || it.code.contains(nameQuery, ignoreCase = true))
        }

        override fun findById(id: UUID): MonsterSpecies? = items.firstOrNull { it.id == id }
    }

    private val fakeAbilityRepo = object : AbilityRepository {
        private val items = listOf(aquaJet, emberClaw)
        override fun findAll(typeFilter: ElementType?): List<Ability> = items.filter {
            typeFilter == null || it.type == typeFilter
        }

        override fun findById(id: UUID): Ability? = items.firstOrNull { it.id == id }
    }

    private val fakeEffectivenessRepo = object : TypeEffectivenessRepository {
        private val matrix = TypeEffectivenessMatrix(
            ElementType.entries.flatMap { attacker ->
                ElementType.entries.map { defender ->
                    TypeEffectiveness(
                        attackingType = attacker,
                        defendingType = defender,
                        multiplier = if (attacker == ElementType.FIRE && defender == ElementType.GRASS) 2.0 else 1.0,
                    )
                }
            },
        )

        override fun loadMatrix(): TypeEffectivenessMatrix = matrix
    }

    @Test
    fun `list species filters by type and trimmed name and rejects invalid types`() {
        val useCase = ListSpeciesUseCase(fakeSpeciesRepo)

        assertEquals(2, useCase.execute(ListSpeciesQuery()).species.size)
        assertEquals(listOf("pyrokit"), useCase.execute(ListSpeciesQuery(type = "fire")).species.map { it.code })
        assertEquals(listOf("aquafin"), useCase.execute(ListSpeciesQuery(name = "  aqua  ")).species.map { it.code })

        assertThrows(DomainValidationException::class.java) {
            useCase.execute(ListSpeciesQuery(type = "MYSTIC"))
        }
    }

    @Test
    fun `get species and ability by id throw domain-specific not found exceptions`() {
        val getSpecies = GetSpeciesByIdUseCase(fakeSpeciesRepo)
        val getAbility = GetAbilityByIdUseCase(fakeAbilityRepo)

        assertEquals("pyrokit", getSpecies.execute(GetSpeciesByIdQuery(pyrokit.id)).code)
        assertEquals("species/pyrokit.svg", getSpecies.execute(GetSpeciesByIdQuery(pyrokit.id)).imageKey)
        assertEquals("ember-claw", getAbility.execute(GetAbilityByIdQuery(emberClaw.id)).code)

        assertThrows(SpeciesNotFoundException::class.java) {
            getSpecies.execute(GetSpeciesByIdQuery(UUID.randomUUID()))
        }
        assertThrows(AbilityNotFoundException::class.java) {
            getAbility.execute(GetAbilityByIdQuery(UUID.randomUUID()))
        }
    }

    @Test
    fun `list abilities and type effectiveness filter cleanly and validate inputs`() {
        val listAbilities = ListAbilitiesUseCase(fakeAbilityRepo)
        assertEquals(1, listAbilities.execute(ListAbilitiesQuery(type = "water")).abilities.size)
        assertThrows(DomainValidationException::class.java) {
            listAbilities.execute(ListAbilitiesQuery(type = "VOID"))
        }

        val getEffectiveness = GetTypeEffectivenessUseCase(fakeEffectivenessRepo)
        val filtered = getEffectiveness.execute(GetTypeEffectivenessQuery("fire", "grass"))
        assertEquals(ElementType.entries.toList(), filtered.types)
        assertEquals(1, filtered.entries.size)
        assertEquals(2.0, filtered.entries.first().multiplier)

        assertThrows(DomainValidationException::class.java) {
            getEffectiveness.execute(GetTypeEffectivenessQuery(attackingType = "NOPE", defendingType = null))
        }
    }
}
