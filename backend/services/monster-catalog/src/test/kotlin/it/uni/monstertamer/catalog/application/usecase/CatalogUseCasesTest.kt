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
    private val tornadoDiFuoco = Ability(
        id = UUID.fromString("a1111111-1111-4111-8111-000000000001"),
        code = "tornado-di-fuoco",
        name = "Tornado di fuoco",
        type = ElementType.FIRE,
        power = 20,
        accuracy = 100,
        description = "Scaglia un vortice rovente contro il bersaglio.",
    )
    private val spiscccc = Ability(
        id = UUID.fromString("a1111111-1111-4111-8111-000000000002"),
        code = "spiscccc",
        name = "Spiscccc",
        type = ElementType.WATER,
        power = 20,
        accuracy = 100,
        description = "Spruzzo d'acqua ad alta pressione.",
    )
    private val polve = MonsterSpecies(
        id = UUID.fromString("51111111-1111-4111-8111-000000000003"),
        code = "polve",
        name = "Polve",
        type = ElementType.FIRE,
        description = "Volpe fulminea.",
        imageKey = "species/polve.png",
        baseStats = SpeciesStats(hp = 90, attack = 20, speed = 29),
        abilities = listOf(tornadoDiFuoco),
    )
    private val margosta = MonsterSpecies(
        id = UUID.fromString("51111111-1111-4111-8111-000000000013"),
        code = "margosta",
        name = "Margosta",
        type = ElementType.WATER,
        description = "Crostaceo muscoloso.",
        imageKey = "species/margosta.png",
        baseStats = SpeciesStats(hp = 120, attack = 30, speed = 15),
        abilities = listOf(spiscccc),
    )

    private val fakeSpeciesRepo = object : SpeciesRepository {
        private val items = listOf(margosta, polve)
        override fun findAll(typeFilter: ElementType?, nameQuery: String?): List<MonsterSpecies> = items.filter {
            (typeFilter == null || it.type == typeFilter) &&
                (nameQuery == null || it.name.contains(nameQuery, ignoreCase = true) || it.code.contains(nameQuery, ignoreCase = true))
        }

        override fun findById(id: UUID): MonsterSpecies? = items.firstOrNull { it.id == id }
    }

    private val fakeAbilityRepo = object : AbilityRepository {
        private val items = listOf(spiscccc, tornadoDiFuoco)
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
        assertEquals(listOf("polve"), useCase.execute(ListSpeciesQuery(type = "fire")).species.map { it.code })
        assertEquals(listOf("margosta"), useCase.execute(ListSpeciesQuery(name = "  marg  ")).species.map { it.code })

        assertThrows(DomainValidationException::class.java) {
            useCase.execute(ListSpeciesQuery(type = "MYSTIC"))
        }
    }

    @Test
    fun `get species and ability by id throw domain-specific not found exceptions`() {
        val getSpecies = GetSpeciesByIdUseCase(fakeSpeciesRepo)
        val getAbility = GetAbilityByIdUseCase(fakeAbilityRepo)

        assertEquals("polve", getSpecies.execute(GetSpeciesByIdQuery(polve.id)).code)
        assertEquals("species/polve.png", getSpecies.execute(GetSpeciesByIdQuery(polve.id)).imageKey)
        assertEquals("tornado-di-fuoco", getAbility.execute(GetAbilityByIdQuery(tornadoDiFuoco.id)).code)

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
