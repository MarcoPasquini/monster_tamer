package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.port.outbound.AbilityRepository
import it.uni.monstertamer.catalog.application.query.ListAbilitiesQuery
import it.uni.monstertamer.catalog.application.result.AbilityCatalogResult
import it.uni.monstertamer.catalog.application.result.AbilityResult
import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class ListAbilitiesUseCase(
    private val abilityRepository: AbilityRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: ListAbilitiesQuery): AbilityCatalogResult {
        val typeFilter = query.type?.takeIf { it.isNotBlank() }?.let { ElementType.parse(it, "type") }
        val abilities = abilityRepository.findAll(typeFilter)
        return AbilityCatalogResult(abilities.map(AbilityResult::from))
    }
}
