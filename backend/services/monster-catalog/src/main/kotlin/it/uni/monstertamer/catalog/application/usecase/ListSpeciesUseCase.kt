package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.port.outbound.SpeciesRepository
import it.uni.monstertamer.catalog.application.query.ListSpeciesQuery
import it.uni.monstertamer.catalog.application.result.SpeciesCatalogResult
import it.uni.monstertamer.catalog.application.result.SpeciesResult
import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class ListSpeciesUseCase(
    private val speciesRepository: SpeciesRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: ListSpeciesQuery): SpeciesCatalogResult {
        val typeFilter = query.type?.takeIf { it.isNotBlank() }?.let { ElementType.parse(it, "type") }
        val normalizedName = query.name?.trim()?.takeIf { it.isNotEmpty() }
        val species = speciesRepository.findAll(typeFilter, normalizedName)
        return SpeciesCatalogResult(species.map(SpeciesResult::from))
    }
}
