package it.uni.monstertamer.collection.adapter.outbound.client

import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import jakarta.enterprise.inject.Instance
import jakarta.enterprise.util.TypeLiteral
import org.eclipse.microprofile.jwt.JsonWebToken
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.UUID

class RestCatalogGatewayTest {
    private val speciesId1 = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val speciesId2 = UUID.fromString("51111111-1111-4111-8111-000000000003")
    private val abilityId = UUID.fromString("a1111111-1111-4111-8111-000000000001")

    private fun validAbility() = CatalogAbilityDto(
        id = abilityId.toString(),
        code = "ember-claw",
        name = "Ember Claw",
        type = "FIRE",
        power = 45,
        accuracy = 100,
        description = "Fire strike",
    )

    private fun validSpecies(id: String = speciesId1.toString()) = CatalogSpeciesDto(
        id = id,
        code = "pyrokit",
        name = "Pyrokit",
        type = "FIRE",
        description = "Fire starter",
        imagePath = "/species/pyrokit.svg",
        baseStats = CatalogSpeciesStatsDto(hp = 95, attack = 26, speed = 24),
        abilities = listOf(validAbility()),
    )

    @Test
    fun `malformed single-species payloads translate to non-retryable CatalogUnavailableException`() {
        val cases: List<Pair<String, CatalogSpeciesDto>> = listOf(
            "unknown species element type" to validSpecies().copy(type = "PLASMA"),
            "unknown ability element type" to validSpecies().copy(abilities = listOf(validAbility().copy(type = "SHADOW"))),
            "blank species code" to validSpecies().copy(code = "   "),
            "blank species name" to validSpecies().copy(name = ""),
            "blank species imagePath" to validSpecies().copy(imagePath = " "),
            "blank ability code" to validSpecies().copy(abilities = listOf(validAbility().copy(code = ""))),
            "blank ability name" to validSpecies().copy(abilities = listOf(validAbility().copy(name = "  "))),
            "invalid species UUID" to validSpecies(id = "not-a-uuid"),
            "invalid ability UUID" to validSpecies().copy(abilities = listOf(validAbility().copy(id = "bad-uuid"))),
            "non-positive base HP" to validSpecies().copy(baseStats = CatalogSpeciesStatsDto(hp = 0, attack = 26, speed = 24)),
            "negative base attack" to validSpecies().copy(baseStats = CatalogSpeciesStatsDto(hp = 95, attack = -1, speed = 24)),
            "non-positive base speed" to validSpecies().copy(baseStats = CatalogSpeciesStatsDto(hp = 95, attack = 26, speed = 0)),
            "non-positive ability power" to validSpecies().copy(abilities = listOf(validAbility().copy(power = 0))),
            "accuracy below 1" to validSpecies().copy(abilities = listOf(validAbility().copy(accuracy = 0))),
            "accuracy above 100" to validSpecies().copy(abilities = listOf(validAbility().copy(accuracy = 101))),
        )

        cases.forEach { (label, badDto) ->
            val client = CountingCatalogRestClient(singleResponse = badDto)
            val gateway = RestCatalogGateway(
                catalogClient = client,
                jsonWebToken = UnresolvableJwtInstance,
                clockPort = FixedClock,
                cacheTtl = Duration.ZERO,
                configuredBearerToken = Optional.of("test-token"),
            )

            val error = assertThrows(CatalogUnavailableException::class.java, {
                gateway.findSpeciesById(speciesId1)
            }, "Case '$label' should throw CatalogUnavailableException")

            assertEquals(1, client.getByIdCalls, "Case '$label' must not retry invalid catalog payloads")
            assertTrue(
                error.cause is DomainValidationException || error.cause is IllegalArgumentException,
                "Case '$label' should preserve validation cause, was ${error.cause}",
            )
        }
    }

    @Test
    fun `malformed list-species payload translates to non-retryable CatalogUnavailableException`() {
        val badSpecies = validSpecies(id = speciesId2.toString()).copy(type = "UNKNOWN_ELEMENT")
        val client = CountingCatalogRestClient(listResponse = CatalogSpeciesListDto(listOf(validSpecies(), badSpecies)))
        val gateway = RestCatalogGateway(
            catalogClient = client,
            jsonWebToken = UnresolvableJwtInstance,
            clockPort = FixedClock,
            cacheTtl = Duration.ZERO,
            configuredBearerToken = Optional.of("test-token"),
        )

        val error = assertThrows(CatalogUnavailableException::class.java) {
            gateway.findSpeciesByIds(setOf(speciesId1, speciesId2))
        }

        assertEquals(1, client.listCalls, "Malformed list payload must not be retried")
        assertTrue(error.cause is DomainValidationException)
    }

    private class CountingCatalogRestClient(
        private val singleResponse: CatalogSpeciesDto? = null,
        private val listResponse: CatalogSpeciesListDto = CatalogSpeciesListDto(emptyList()),
    ) : CatalogRestClient {
        var getByIdCalls = 0
        var listCalls = 0

        override fun getSpeciesById(
            speciesId: String,
            authorization: String,
            correlationId: String?,
        ): CatalogSpeciesDto {
            getByIdCalls++
            return requireNotNull(singleResponse)
        }

        override fun listSpecies(
            authorization: String,
            correlationId: String?,
        ): CatalogSpeciesListDto {
            listCalls++
            return listResponse
        }
    }

    private object FixedClock : ClockPort {
        override fun now(): Instant = Instant.parse("2026-12-07T15:00:00Z")
    }

    private object UnresolvableJwtInstance : Instance<JsonWebToken> {
        override fun get(): JsonWebToken = throw UnsupportedOperationException("No active JWT")
        override fun select(vararg qualifiers: Annotation): Instance<JsonWebToken> = this
        override fun <U : JsonWebToken> select(subtype: Class<U>, vararg qualifiers: Annotation): Instance<U> =
            throw UnsupportedOperationException()
        override fun <U : JsonWebToken> select(subtype: TypeLiteral<U>, vararg qualifiers: Annotation): Instance<U> =
            throw UnsupportedOperationException()
        override fun isUnsatisfied(): Boolean = true
        override fun isAmbiguous(): Boolean = false
        override fun destroy(instance: JsonWebToken) = Unit
        override fun getHandle(): Instance.Handle<JsonWebToken> = throw UnsupportedOperationException()
        override fun handles(): MutableIterable<Instance.Handle<JsonWebToken>> = mutableListOf()
        override fun iterator(): MutableIterator<JsonWebToken> = mutableListOf<JsonWebToken>().iterator()
    }
}
