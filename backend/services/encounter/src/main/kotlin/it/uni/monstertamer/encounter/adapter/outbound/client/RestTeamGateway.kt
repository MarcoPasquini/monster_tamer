package it.uni.monstertamer.encounter.adapter.outbound.client

import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.encounter.application.exception.EncounterSettlementPendingException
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
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestTeamGateway(
    @RestClient
    private val teamRestClient: TeamRestClient,
    private val objectMapper: ObjectMapper,
) : TeamGateway {
    override fun fetchAndValidateActiveTeam(playerId: UUID, lastCompletedEncounterId: UUID?): ValidatedTeamSnapshot {
        val dto = validateTeamWithRetry(playerId, lastCompletedEncounterId)
        val returnedPlayerId = try {
            UUID.fromString(dto.playerId)
        } catch (exception: IllegalArgumentException) {
            throw TeamServiceUnavailableException("Collection & Team returned malformed playerId", exception)
        }
        if (returnedPlayerId != playerId) {
            throw OwnershipViolationException("Collection & Team returned a team not belonging to player '$playerId'")
        }
        if (!dto.valid || dto.slots.isEmpty()) {
            val firstError = dto.validationErrors.firstOrNull() ?: ERR_TEAM_EMPTY
            throw DomainRuleException(
                code = firstError,
                title = INVALID_TEAM_TITLE,
                message = defaultMessageFor(firstError),
            )
        }
        if (dto.slots.size > TeamMemberSnapshot.MAX_TEAM_SIZE) {
            throw DomainRuleException(
                code = "TEAM_TOO_LARGE",
                title = INVALID_TEAM_TITLE,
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
                title = INVALID_TEAM_TITLE,
                message = exception.message,
            )
        } catch (exception: IllegalArgumentException) {
            throw TeamServiceUnavailableException("Collection & Team returned malformed team data", exception)
        }

        if (members.distinctBy { it.ownedMonsterId }.size != members.size) {
            throw DomainRuleException(
                code = "TEAM_DUPLICATE_MONSTER",
                title = INVALID_TEAM_TITLE,
                message = "Duplicate monsters are not allowed in an encounter team",
            )
        }
        if (members.distinctBy { it.slotPosition }.size != members.size) {
            throw DomainRuleException(
                code = "TEAM_INVALID_SLOTS",
                title = INVALID_TEAM_TITLE,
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

    private fun validateTeamWithRetry(playerId: UUID, lastCompletedEncounterId: UUID?): CurrentTeamClientDto {
        val request = ValidateTeamClientRequest(
            playerId = playerId.toString(),
            lastCompletedEncounterId = lastCompletedEncounterId?.toString(),
        )
        val correlationId = currentCorrelationId()
        var lastException: Exception? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            val response = try {
                teamRestClient.validateTeam(correlationId, request)
            } catch (exception: WebApplicationException) {
                exception.response ?: run {
                    lastException = exception
                    if (attempt == MAX_ATTEMPTS - 1) {
                        throw TeamServiceUnavailableException("Collection & Team request failed without a response", exception)
                    }
                    continue
                }
            } catch (exception: OidcClientException) {
                throw TeamServiceUnavailableException(
                    "Unable to acquire Keycloak service token for Collection & Team",
                    exception,
                )
            } catch (exception: ProcessingException) {
                lastException = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw TeamServiceUnavailableException("Collection & Team request timed out or failed", exception)
                }
                LOGGER.warnf("Retrying Collection & Team validateTeam after transport error (attempt %d)", attempt + 1)
                continue
            }

            try {
                val status = response.status
                val rawBody = readBodySafely(response)
                if (status == Response.Status.OK.statusCode) {
                    return parseTeamBody(rawBody)
                }
                if (status == Response.Status.CONFLICT.statusCode) {
                    val problem = parseProblemBody(rawBody)
                    if (problem.code == ERR_SETTLEMENT_PENDING) {
                        throw EncounterSettlementPendingException(lastCompletedEncounterId ?: UUID(0L, 0L))
                    }
                }
                if (status == HTTP_UNPROCESSABLE_ENTITY) {
                    throw toDomainRuleException(rawBody)
                }
                val retryable = status >= HTTP_INTERNAL_ERROR || status in RETRYABLE_CLIENT_STATUSES
                if (!retryable || attempt == MAX_ATTEMPTS - 1) {
                    throw TeamServiceUnavailableException("Collection & Team request failed with status $status")
                }
                LOGGER.warnf("Retrying Collection & Team validateTeam after status %d (attempt %d)", status, attempt + 1)
            } finally {
                response.close()
            }
        }
        throw TeamServiceUnavailableException("Collection & Team unavailable", lastException)
    }

    private fun parseTeamBody(rawBody: String): CurrentTeamClientDto = try {
        objectMapper.readValue(rawBody, CurrentTeamClientDto::class.java)
    } catch (exception: JacksonException) {
        throw TeamServiceUnavailableException("Collection & Team returned malformed team JSON", exception)
    }

    private fun parseProblemBody(rawBody: String): TeamProblemClientDto = try {
        objectMapper.readValue(rawBody, TeamProblemClientDto::class.java)
    } catch (_: JacksonException) {
        TeamProblemClientDto()
    }

    private fun toDomainRuleException(rawBody: String): DomainRuleException {
        val problem = parseProblemBody(rawBody)
        val code = problem.code?.takeIf(String::isNotBlank) ?: ERR_TEAM_EMPTY
        return DomainRuleException(
            code = code,
            title = problem.title?.takeIf(String::isNotBlank) ?: INVALID_TEAM_TITLE,
            message = problem.detail?.takeIf(String::isNotBlank) ?: defaultMessageFor(code),
        )
    }

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Failed to read Collection & Team response body")
        ""
    }

    private fun defaultMessageFor(errorCode: String): String = when (errorCode) {
        ERR_TEAM_EMPTY -> "Select at least one monster before starting an encounter"
        ERR_TEAM_MONSTER_INELIGIBLE -> "Remove or heal exhausted monsters before starting an encounter"
        else -> "Active team failed validation ($errorCode)"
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
        private const val INVALID_TEAM_TITLE = "Active team is not valid for an encounter"
        private const val ERR_TEAM_EMPTY = "TEAM_EMPTY"
        private const val ERR_TEAM_MONSTER_INELIGIBLE = "TEAM_MONSTER_INELIGIBLE"
        private const val ERR_SETTLEMENT_PENDING = "ENCOUNTER_SETTLEMENT_PENDING"
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
        private const val HTTP_INTERNAL_ERROR = 500
        private const val MAX_ATTEMPTS = 2
        private val RETRYABLE_CLIENT_STATUSES = setOf(408, 429)
        private val LOGGER = Logger.getLogger(RestTeamGateway::class.java)
    }
}
