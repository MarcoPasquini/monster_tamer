package it.uni.monstertamer.catalog.application.usecase

import it.uni.monstertamer.catalog.application.port.outbound.TypeEffectivenessRepository
import it.uni.monstertamer.catalog.application.query.GetTypeEffectivenessQuery
import it.uni.monstertamer.catalog.application.result.TypeEffectivenessEntryResult
import it.uni.monstertamer.catalog.application.result.TypeEffectivenessResult
import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class GetTypeEffectivenessUseCase(
    private val typeEffectivenessRepository: TypeEffectivenessRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(query: GetTypeEffectivenessQuery): TypeEffectivenessResult {
        val attacking = query.attackingType?.takeIf { it.isNotBlank() }?.let {
            ElementType.parse(it, "attackingType")
        }
        val defending = query.defendingType?.takeIf { it.isNotBlank() }?.let {
            ElementType.parse(it, "defendingType")
        }
        val matrix = typeEffectivenessRepository.loadMatrix()
        val entries = matrix.filter(attacking, defending).map(TypeEffectivenessEntryResult::from)
        return TypeEffectivenessResult(
            types = ElementType.entries.toList(),
            entries = entries,
        )
    }
}
