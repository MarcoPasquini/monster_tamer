package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.exception.AbilityNotFoundException
import it.uni.monstertamer.catalog.application.port.outbound.AbilityRepository
import it.uni.monstertamer.catalog.application.query.GetAbilityByIdQuery
import it.uni.monstertamer.catalog.application.result.AbilityResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class GetAbilityByIdUseCase(
    private val abilityRepository: AbilityRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetAbilityByIdQuery): AbilityResult {
        val ability = abilityRepository.findById(query.abilityId)
            ?: throw AbilityNotFoundException(query.abilityId)
        return AbilityResult.from(ability)
    }
}
