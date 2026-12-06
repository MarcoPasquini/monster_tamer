package it.uni.monstertamer.encounter.adapter.outbound.client

import io.quarkus.arc.Arc
import it.uni.monstertamer.encounter.application.exception.CatalogUnavailableException
import it.uni.monstertamer.encounter.application.port.outbound.CatalogGateway
import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import it.uni.monstertamer.stats.BaseStats
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Instance
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@ApplicationScoped
class RestCatalogGateway(
    @RestClient
    private val catalogRestClient: CatalogRestClient,
    private val jsonWebToken: Instance<JsonWebToken>,
    private val clockPort: ClockPort,
    @ConfigProperty(name = "encounter.catalog.cache-ttl", defaultValue = "PT5M")
    private val cacheTtl: Duration,
) : CatalogGateway {
    private val speciesCache = ConcurrentHashMap<UUID, CachedSpecies>()

    @Volatile
    private var allSpeciesExpiresAt: Instant = Instant.EPOCH

    @Volatile
    private var cachedMatrix: CachedMatrix? = null

    override fun listAllSpecies(): List<SpeciesCatalogSnapshot> {
        val now = clockPort.now()
        if (cacheTtl > Duration.ZERO && now.isBefore(allSpeciesExpiresAt) && speciesCache.isNotEmpty()) {
            return speciesCache.values.map { it.species }.sortedBy { it.code }
        }
        val fetched = executeWithRetry("listAllSpecies") {
            try {
                val auth = resolveAuthorizationHeader()
                val response = catalogRestClient.listSpecies(auth, currentCorrelationId())
                response.species.map(::toDomain)
            } catch (exception: WebApplicationException) {
                throw CatalogUnavailableException(
                    "Monster Catalog species request failed with status ${exception.response?.status}",
                    exception,
                )
            }
        }
        if (cacheTtl > Duration.ZERO) {
            val expiresAt = clockPort.now().plus(cacheTtl)
            for (species in fetched) {
                speciesCache[species.id] = CachedSpecies(species, expiresAt)
            }
            allSpeciesExpiresAt = expiresAt
        }
        return fetched.sortedBy { it.code }
    }

    override fun findSpeciesById(speciesId: UUID): SpeciesCatalogSnapshot? {
        val now = clockPort.now()
        if (cacheTtl > Duration.ZERO) {
            val hit = speciesCache[speciesId]
            if (hit != null && now.isBefore(hit.expiresAt)) {
                return hit.species
            }
        }
        return executeWithRetry("findSpeciesById") {
            try {
                val auth = resolveAuthorizationHeader()
                val dto = catalogRestClient.getSpeciesById(speciesId.toString(), auth, currentCorrelationId())
                val mapped = toDomain(dto)
                if (cacheTtl > Duration.ZERO) {
                    speciesCache[speciesId] = CachedSpecies(mapped, clockPort.now().plus(cacheTtl))
                }
                mapped
            } catch (exception: WebApplicationException) {
                if (exception.response?.status == HTTP_NOT_FOUND) {
                    null
                } else {
                    throw CatalogUnavailableException(
                        "Monster Catalog getSpeciesById failed with status ${exception.response?.status}",
                        exception,
                    )
                }
            }
        }
    }

    override fun loadTypeEffectiveness(): TypeEffectivenessLookup {
        val now = clockPort.now()
        val current = cachedMatrix
        if (cacheTtl > Duration.ZERO && current != null && now.isBefore(current.expiresAt)) {
            return current.lookup
        }
        val loaded = executeWithRetry("loadTypeEffectiveness") {
            try {
                val auth = resolveAuthorizationHeader()
                val dto = catalogRestClient.getTypeEffectiveness(auth, currentCorrelationId())
                toEffectivenessLookup(dto)
            } catch (exception: WebApplicationException) {
                throw CatalogUnavailableException(
                    "Monster Catalog type-effectiveness request failed with status ${exception.response?.status}",
                    exception,
                )
            }
        }
        if (cacheTtl > Duration.ZERO) {
            cachedMatrix = CachedMatrix(loaded, clockPort.now().plus(cacheTtl))
        }
        return loaded
    }

    private fun <T> executeWithRetry(operation: String, block: () -> T): T {
        var lastException: Exception? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            try {
                return block()
            } catch (exception: CatalogUnavailableException) {
                lastException = exception
                if (!isRetryable(exception.cause) || attempt == MAX_ATTEMPTS - 1) {
                    throw exception
                }
                LOGGER.warnf("Retrying Monster Catalog %s after transient failure (attempt %d)", operation, attempt + 1)
            } catch (exception: ProcessingException) {
                lastException = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw CatalogUnavailableException(
                        "Monster Catalog request timed out or failed during $operation",
                        exception,
                    )
                }
                LOGGER.warnf("Retrying Monster Catalog %s after transport error (attempt %d)", operation, attempt + 1)
            }
        }
        throw CatalogUnavailableException("Monster Catalog unavailable during $operation", lastException)
    }

    private fun isRetryable(cause: Throwable?): Boolean = when (cause) {
        is WebApplicationException -> (cause.response?.status ?: HTTP_INTERNAL_ERROR) >= HTTP_INTERNAL_ERROR
        is ProcessingException -> true
        else -> false
    }

    private fun resolveAuthorizationHeader(): String {
        val requestActive = Arc.container()?.requestContext()?.isActive == true
        val activeToken = if (requestActive && jsonWebToken.isResolvable) jsonWebToken.get() else null
        val rawJwt = activeToken?.rawToken
        if (!rawJwt.isNullOrBlank()) {
            return "Bearer $rawJwt"
        }
        throw CatalogUnavailableException("No authenticated bearer token available for Monster Catalog request")
    }

    private fun currentCorrelationId(): String? = MDC.get("correlationId")?.toString()

    private fun toDomain(dto: CatalogSpeciesDto): SpeciesCatalogSnapshot = try {
        SpeciesCatalogSnapshot(
            id = UUID.fromString(dto.id),
            code = dto.code,
            name = dto.name,
            type = ElementType.parse(dto.type, "speciesType"),
            description = dto.description,
            imageUrl = dto.imageUrl,
            baseStats = BaseStats(
                hp = dto.baseStats.hp,
                attack = dto.baseStats.attack,
                speed = dto.baseStats.speed,
            ),
            abilities = dto.abilities.map { ability ->
                AbilitySnapshot(
                    id = UUID.fromString(ability.id),
                    code = ability.code,
                    name = ability.name,
                    type = ElementType.parse(ability.type, "abilityType"),
                    power = ability.power,
                    accuracy = ability.accuracy,
                    description = ability.description,
                )
            },
        )
    } catch (exception: DomainValidationException) {
        throw CatalogUnavailableException("Monster Catalog returned an invalid species payload", exception)
    } catch (exception: IllegalArgumentException) {
        throw CatalogUnavailableException("Monster Catalog returned a malformed species payload", exception)
    }

    private fun toEffectivenessLookup(dto: CatalogTypeEffectivenessDto): TypeEffectivenessLookup = try {
        val multipliers = LinkedHashMap<Pair<ElementType, ElementType>, Double>(dto.entries.size)
        for (entry in dto.entries) {
            val pair = ElementType.parse(entry.attackingType) to ElementType.parse(entry.defendingType)
            multipliers[pair] = entry.multiplier
        }
        TypeEffectivenessLookup.fromMultipliers(multipliers)
    } catch (exception: DomainValidationException) {
        throw CatalogUnavailableException("Monster Catalog returned an invalid effectiveness matrix", exception)
    } catch (exception: IllegalArgumentException) {
        throw CatalogUnavailableException("Monster Catalog returned a malformed effectiveness matrix", exception)
    }

    private data class CachedSpecies(
        val species: SpeciesCatalogSnapshot,
        val expiresAt: Instant,
    )

    private data class CachedMatrix(
        val lookup: TypeEffectivenessLookup,
        val expiresAt: Instant,
    )

    companion object {
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_INTERNAL_ERROR = 500
        private const val MAX_ATTEMPTS = 2
        private val LOGGER = Logger.getLogger(RestCatalogGateway::class.java)
    }
}
