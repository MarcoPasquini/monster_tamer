package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.exception.SpeciesNotFoundException
import it.uni.monstertamer.catalog.application.port.outbound.SpeciesRepository
import it.uni.monstertamer.catalog.application.query.GetSpeciesByIdQuery
import it.uni.monstertamer.catalog.application.result.SpeciesResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class GetSpeciesByIdUseCase(
    private val speciesRepository: SpeciesRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetSpeciesByIdQuery): SpeciesResult {
        val species = speciesRepository.findById(query.speciesId)
            ?: throw SpeciesNotFoundException(query.speciesId)
        return SpeciesResult.from(species)
    }
}
