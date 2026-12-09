package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.PotionCatalog
import it.uni.monstertamer.economy.application.result.PotionOptionResult
import it.uni.monstertamer.economy.application.result.toResult
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class GetPotionOptionsUseCase(
    private val potionCatalog: PotionCatalog,
) {
    fun execute(): List<PotionOptionResult> = potionCatalog.allRules().map { it.toResult() }
}
