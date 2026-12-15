package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.EncounterRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamActiveEncounterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterDto
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamEncounterOptionsDto
import it.uni.monstertamer.bff.application.port.outbound.EncounterGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.ActiveEncounterSnapshot
import it.uni.monstertamer.bff.application.result.BattleMonsterSnapshot
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.EncounterSnapshot
import it.uni.monstertamer.bff.application.result.ImmediateOutcomeSnapshot
import it.uni.monstertamer.bff.application.result.OpponentBattleSnapshot
import it.uni.monstertamer.bff.application.result.OpponentOptionSnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestEncounterGateway(
    @RestClient private val client: EncounterRestClient,
    private val errorSupport: UpstreamErrorSupport,
) : EncounterGateway {
    override fun getActiveEncounter(correlationId: String): Uni<UpstreamResult<ActiveEncounterSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ENCOUNTER,
            operation = "getActiveEncounter",
            dtoClass = DownstreamActiveEncounterDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                ActiveEncounterSnapshot(
                    active = dto.active,
                    encounter = dto.encounter?.let(::toEncounter),
                )
            },
            supplier = { client.getActiveEncounter(correlationId) },
        )

    override fun getEncounterOptions(correlationId: String): Uni<UpstreamResult<EncounterOptionsSnapshot>> =
        errorSupport.execute(
            service = UpstreamService.ENCOUNTER,
            operation = "getEncounterOptions",
            dtoClass = DownstreamEncounterOptionsDto::class.java,
            allowRetry = false,
            correlationId = correlationId,
            mapper = { dto ->
                EncounterOptionsSnapshot(
                    optionGenerationId = UUID.fromString(dto.optionGenerationId),
                    playerId = UUID.fromString(dto.playerId),
                    teamVersion = dto.teamVersion,
                    teamHarmonicLevel = dto.teamHarmonicLevel,
                    options = dto.options.map { option ->
                        OpponentOptionSnapshot(
                            speciesId = UUID.fromString(option.speciesId),
                            speciesCode = option.speciesCode,
                            speciesName = option.speciesName,
                            elementType = option.elementType,
                            description = option.description,
                            imageUrl = option.imageUrl,
                            level = option.level,
                            threshold = option.threshold,
                            maxHp = option.maxHp,
                            attack = option.attack,
                            speed = option.speed,
                            abilities = option.abilities.map(DownstreamMappingSupport::toEncounterAbility),
                        )
                    },
                    createdAt = dto.createdAt,
                    updatedAt = dto.updatedAt,
                )
            },
            supplier = { client.getEncounterOptions(correlationId) },
        )

    private fun toEncounter(dto: DownstreamEncounterDto): EncounterSnapshot = EncounterSnapshot(
        encounterId = UUID.fromString(dto.encounterId),
        playerId = UUID.fromString(dto.playerId),
        optionGenerationId = UUID.fromString(dto.optionGenerationId),
        status = dto.status,
        phase = dto.phase,
        version = dto.version,
        turnNumber = dto.turnNumber,
        threshold = dto.threshold,
        activeMonsterId = UUID.fromString(dto.activeMonsterId),
        flightPenaltyMonsterId = dto.flightPenaltyMonsterId?.let(UUID::fromString),
        teamMonsters = dto.teamMonsters.map { member ->
            BattleMonsterSnapshot(
                slotPosition = member.slotPosition,
                ownedMonsterId = UUID.fromString(member.ownedMonsterId),
                speciesId = UUID.fromString(member.speciesId),
                speciesCode = member.speciesCode,
                speciesName = member.speciesName,
                elementType = member.elementType,
                imageUrl = member.imageUrl,
                level = member.level,
                currentHp = member.currentHp,
                maxHp = member.maxHp,
                attack = member.attack,
                speed = member.speed,
                alive = member.alive,
                active = member.active,
                abilities = member.abilities.map(DownstreamMappingSupport::toEncounterAbility),
            )
        },
        opponent = OpponentBattleSnapshot(
            speciesId = UUID.fromString(dto.opponent.speciesId),
            speciesCode = dto.opponent.speciesCode,
            speciesName = dto.opponent.speciesName,
            elementType = dto.opponent.elementType,
            description = dto.opponent.description,
            imageUrl = dto.opponent.imageUrl,
            level = dto.opponent.level,
            threshold = dto.opponent.threshold,
            currentHp = dto.opponent.currentHp,
            maxHp = dto.opponent.maxHp,
            attack = dto.opponent.attack,
            speed = dto.opponent.speed,
            alive = dto.opponent.alive,
            abilities = dto.opponent.abilities.map(DownstreamMappingSupport::toEncounterAbility),
        ),
        immediateResult = dto.immediateResult?.let { ir ->
            ImmediateOutcomeSnapshot(
                outcome = ir.outcome,
                completedAt = ir.completedAt,
                totalTurns = ir.totalTurns,
                threshold = ir.threshold,
                flightPenaltyMonsterId = ir.flightPenaltyMonsterId?.let(UUID::fromString),
                settlementQueued = ir.settlementQueued,
            )
        },
        startedAt = dto.startedAt,
        updatedAt = dto.updatedAt,
        completedAt = dto.completedAt,
    )
}
