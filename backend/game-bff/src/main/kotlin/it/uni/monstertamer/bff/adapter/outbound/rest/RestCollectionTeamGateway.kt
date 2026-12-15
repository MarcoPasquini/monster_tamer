package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.CollectionTeamRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamRosterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamTeamDto
import it.uni.monstertamer.bff.application.port.outbound.CollectionTeamGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.RosterSnapshot
import it.uni.monstertamer.bff.application.result.TeamSlotSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestCollectionTeamGateway(
    @RestClient private val client: CollectionTeamRestClient,
    private val errorSupport: UpstreamErrorSupport,
) : CollectionTeamGateway {
    override fun listRoster(correlationId: String): Uni<UpstreamResult<RosterSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.COLLECTION_TEAM,
            operation = "listRoster",
            dtoClass = DownstreamRosterDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                RosterSnapshot(
                    monsters = dto.monsters.map(DownstreamMappingSupport::toOwnedMonster),
                    totalCount = dto.totalCount,
                    availableCount = dto.availableCount,
                    knockedDownCount = dto.knockedDownCount,
                )
            },
            supplier = { client.listRoster(correlationId) },
        )

    override fun getCurrentTeam(correlationId: String): Uni<UpstreamResult<TeamSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.COLLECTION_TEAM,
            operation = "getCurrentTeam",
            dtoClass = DownstreamTeamDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                TeamSnapshot(
                    teamId = dto.teamId?.let(UUID::fromString),
                    playerId = UUID.fromString(dto.playerId),
                    version = dto.version,
                    valid = dto.valid,
                    validationErrors = dto.validationErrors,
                    slots = dto.slots.map { slot ->
                        TeamSlotSnapshot(
                            slotPosition = slot.slotPosition,
                            monster = DownstreamMappingSupport.toOwnedMonster(slot.monster),
                        )
                    },
                    updatedAt = dto.updatedAt,
                )
            },
            supplier = { client.getCurrentTeam(correlationId) },
        )
}
