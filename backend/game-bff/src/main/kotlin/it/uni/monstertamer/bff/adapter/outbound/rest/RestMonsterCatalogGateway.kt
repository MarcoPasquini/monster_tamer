package it.uni.monstertamer.bff.adapter.outbound.rest

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.adapter.outbound.rest.client.MonsterCatalogRestClient
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamSpeciesCatalogDto
import it.uni.monstertamer.bff.application.port.outbound.MonsterCatalogGateway
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.application.result.SpeciesStatsResult
import it.uni.monstertamer.bff.application.result.StarterSpeciesSnapshot
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.rest.client.inject.RestClient
import java.util.UUID

@ApplicationScoped
class RestMonsterCatalogGateway(
    @RestClient private val client: MonsterCatalogRestClient,
    private val errorSupport: UpstreamErrorSupport,
) : MonsterCatalogGateway {
    override fun listSpecies(correlationId: String): Uni<UpstreamResult<List<StarterSpeciesSnapshot>>> =
        errorSupport.execute(
            service = UpstreamService.MONSTER_CATALOG,
            operation = "listSpecies",
            dtoClass = DownstreamSpeciesCatalogDto::class.java,
            allowRetry = true,
            correlationId = correlationId,
            mapper = { dto ->
                dto.species.map { species ->
                    StarterSpeciesSnapshot(
                        id = UUID.fromString(species.id),
                        code = species.code,
                        name = species.name,
                        type = species.type,
                        description = species.description,
                        imageUrl = species.imageUrl,
                        asciiArtUrl = species.asciiArtUrl,
                        baseStats = SpeciesStatsResult(
                            hp = species.baseStats.hp,
                            attack = species.baseStats.attack,
                            speed = species.baseStats.speed,
                        ),
                        abilities = species.abilities.map(DownstreamMappingSupport::toCatalogAbility),
                    )
                }
            },
            supplier = { client.listSpecies(correlationId) },
        )
}
