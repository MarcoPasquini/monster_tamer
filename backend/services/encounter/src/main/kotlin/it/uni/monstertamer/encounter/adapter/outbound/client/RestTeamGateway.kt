package it.uni.monstertamer.encounter.adapter.outbound.client

import io.quarkus.arc.Arc
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.exception.TeamServiceUnavailableException
import it.uni.monstertamer.encounter.application.port.outbound.TeamGateway
import it.uni.monstertamer.encounter.application.port.outbound.ValidatedTeamSnapshot
import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Instance
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestTeamGateway(
    @RestClient
    private val teamRestClient: TeamRestClient,
    private val jsonWebToken: Instance<JsonWebToken>,
) : TeamGateway {
    override fun fetchAndValidateActiveTeam(playerId: UUID): ValidatedTeamSnapshot {
        val dto = fetchCurrentTeamWithRetry()
        if (dto.playerId.isBlank() || UUID.fromString(dto.playerId) != playerId) {
            throw OwnershipViolationException("Collection & Team returned a team not belonging to player '$playerId'")
        }
        if (!dto.valid || dto.slots.isEmpty()) {
            val firstError = dto.validationErrors.firstOrNull() ?: ERR_TEAM_EMPTY
            throw DomainRuleException(
                code = firstError,
                title = "Active team is not valid for an encounter",
                message = when (firstError) {
                    ERR_TEAM_EMPTY -> "Select at least one monster before starting an encounter"
                    ERR_TEAM_MONSTER_INELIGIBLE -> "Remove or heal exhausted monsters before starting an encounter"
                    else -> "Active team failed validation ($firstError)"
                },
            )
        }
        if (dto.slots.size > TeamMemberSnapshot.MAX_TEAM_SIZE) {
            throw DomainRuleException(
                code = "TEAM_TOO_LARGE",
                title = "Active team is not valid for an encounter",
                message = "A team cannot exceed ${TeamMemberSnapshot.MAX_TEAM_SIZE} monsters",
            )
        }

        val members = try {
            dto.slots.sortedBy { it.slotPosition }.map { slot ->
                if (slot.monster.playerId.isNotBlank() && UUID.fromString(slot.monster.playerId) != playerId) {
                    throw OwnershipViolationException(
                        "Collection & Team returned a slot monster not owned by player '$playerId'",
                    )
                }
                toMemberSnapshot(slot)
            }
        } catch (exception: DomainValidationException) {
            throw DomainRuleException(
                code = ERR_TEAM_MONSTER_INELIGIBLE,
                title = "Active team is not valid for an encounter",
                message = exception.message,
            )
        } catch (exception: IllegalArgumentException) {
            throw TeamServiceUnavailableException("Collection & Team returned malformed team data", exception)
        }

        if (members.distinctBy { it.ownedMonsterId }.size != members.size) {
            throw DomainRuleException(
                code = "TEAM_DUPLICATE_MONSTER",
                title = "Active team is not valid for an encounter",
                message = "Duplicate monsters are not allowed in an encounter team",
            )
        }
        if (members.distinctBy { it.slotPosition }.size != members.size) {
            throw DomainRuleException(
                code = "TEAM_INVALID_SLOTS",
                title = "Active team is not valid for an encounter",
                message = "Duplicate team slot positions are not allowed",
            )
        }

        return ValidatedTeamSnapshot(
            teamId = dto.teamId?.takeIf { it.isNotBlank() }?.let(UUID::fromString),
            playerId = playerId,
            version = dto.version,
            members = members,
        )
    }

    private fun fetchCurrentTeamWithRetry(): CurrentTeamClientDto {
        var lastException: Exception? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            try {
                val auth = resolveAuthorizationHeader()
                return teamRestClient.getCurrentTeam(auth, currentCorrelationId())
            } catch (exception: WebApplicationException) {
                lastException = exception
                val status = exception.response?.status ?: HTTP_INTERNAL_ERROR
                if (status < HTTP_INTERNAL_ERROR || attempt == MAX_ATTEMPTS - 1) {
                    throw TeamServiceUnavailableException(
                        "Collection & Team request failed with status $status",
                        exception,
                    )
                }
                LOGGER.warnf("Retrying Collection & Team getCurrentTeam after status %d (attempt %d)", status, attempt + 1)
            } catch (exception: ProcessingException) {
                lastException = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw TeamServiceUnavailableException(
                        "Collection & Team request timed out or failed",
                        exception,
                    )
                }
                LOGGER.warnf("Retrying Collection & Team getCurrentTeam after transport error (attempt %d)", attempt + 1)
            }
        }
        throw TeamServiceUnavailableException("Collection & Team unavailable", lastException)
    }

    private fun resolveAuthorizationHeader(): String {
        val requestActive = Arc.container()?.requestContext()?.isActive == true
        val activeToken = if (requestActive && jsonWebToken.isResolvable) jsonWebToken.get() else null
        val rawJwt = activeToken?.rawToken
        if (!rawJwt.isNullOrBlank()) {
            return "Bearer $rawJwt"
        }
        throw TeamServiceUnavailableException("No authenticated bearer token available for Collection & Team request")
    }

    private fun currentCorrelationId(): String? = MDC.get("correlationId")?.toString()

    private fun toMemberSnapshot(slot: TeamSlotClientDto): TeamMemberSnapshot {
        val m = slot.monster
        if (m.status != "AVAILABLE" || m.currentHp <= 0) {
            throw DomainValidationException(
                "Remove or heal exhausted monsters before starting an encounter",
                "currentHp",
            )
        }
        val image = m.imageUrl?.takeIf { it.isNotBlank() }
            ?: m.imagePath?.takeIf { it.isNotBlank() }
            ?: "/api/v1/catalog/assets/species/${m.speciesCode}.svg"

        return TeamMemberSnapshot(
            slotPosition = slot.slotPosition,
            ownedMonsterId = UUID.fromString(m.id),
            speciesId = UUID.fromString(m.speciesId),
            speciesCode = m.speciesCode,
            speciesName = m.speciesName,
            elementType = ElementType.parse(m.elementType, "elementType"),
            imageUrl = image,
            level = m.level,
            initialHp = m.currentHp,
            maxHp = m.maxHp,
            attack = m.attack,
            speed = m.speed,
            abilities = m.abilities.map { ab ->
                AbilitySnapshot(
                    id = UUID.fromString(ab.id),
                    code = ab.code,
                    name = ab.name,
                    type = ElementType.parse(ab.type, "ability.type"),
                    power = ab.power,
                    accuracy = ab.accuracy,
                    description = ab.description,
                )
            },
        )
    }

    companion object {
        private const val ERR_TEAM_EMPTY = "TEAM_EMPTY"
        private const val ERR_TEAM_MONSTER_INELIGIBLE = "TEAM_MONSTER_INELIGIBLE"
        private const val HTTP_INTERNAL_ERROR = 500
        private const val MAX_ATTEMPTS = 2
        private val LOGGER = Logger.getLogger(RestTeamGateway::class.java)
    }
}
