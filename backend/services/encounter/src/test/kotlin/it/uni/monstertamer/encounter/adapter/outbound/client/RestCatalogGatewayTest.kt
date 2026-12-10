package it.uni.monstertamer.encounter.adapter.outbound.client

import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import jakarta.enterprise.inject.Vetoed
import jakarta.ws.rs.WebApplicationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class RestCatalogGatewayTest {
    private var currentInstant = Instant.parse("2026-12-09T12:00:00Z")
    private val clock = object : ClockPort {
        override fun now(): Instant = currentInstant
    }

    @Test
    fun `catalog list refresh evicts missing species from list and detail caches`() {
        val removedSpecies = species("retired")
        val retainedSpecies = species("retained")
        val client = FakeCatalogRestClient(listOf(removedSpecies, retainedSpecies))
        val gateway = RestCatalogGateway(client, clock, Duration.ofMinutes(5))

        assertEquals(listOf("retained", "retired"), gateway.listAllSpecies().map { it.code })

        client.species = listOf(retainedSpecies)
        assertEquals(listOf("retained", "retired"), gateway.listAllSpecies().map { it.code })

        currentInstant = currentInstant.plus(Duration.ofMinutes(5))
        assertEquals(listOf("retained"), gateway.listAllSpecies().map { it.code })
        assertNull(gateway.findSpeciesById(UUID.fromString(removedSpecies.id)))
        assertEquals(1, client.getByIdCalls)

        currentInstant = currentInstant.plus(Duration.ofMinutes(5))
        assertEquals(listOf("retained"), gateway.listAllSpecies().map { it.code })
        assertEquals(3, client.listCalls)
    }

    private fun species(code: String): CatalogSpeciesDto = CatalogSpeciesDto(
        id = UUID.nameUUIDFromBytes(code.toByteArray()).toString(),
        code = code,
        name = code,
        type = "NORMAL",
        description = code,
        imageUrl = "/api/v1/catalog/assets/species/$code.svg",
        baseStats = CatalogStatsDto(hp = 100, attack = 20, speed = 20),
        abilities = listOf(
            CatalogAbilityDto(
                id = UUID.nameUUIDFromBytes("$code-ability".toByteArray()).toString(),
                code = "$code-ability",
                name = "$code ability",
                type = "NORMAL",
                power = 40,
                accuracy = 100,
                description = "$code ability",
            ),
        ),
    )

    @Vetoed
    private class FakeCatalogRestClient(
        var species: List<CatalogSpeciesDto>,
    ) : CatalogRestClient {
        var listCalls = 0
        var getByIdCalls = 0

        override fun listSpecies(correlationId: String?): CatalogSpeciesListDto {
            listCalls++
            return CatalogSpeciesListDto(species)
        }

        override fun getSpeciesById(speciesId: String, correlationId: String?): CatalogSpeciesDto {
            getByIdCalls++
            return species.firstOrNull { it.id == speciesId } ?: throw WebApplicationException(404)
        }

        override fun getTypeEffectiveness(correlationId: String?): CatalogTypeEffectivenessDto =
            throw UnsupportedOperationException("Not used by this test")
    }
}
