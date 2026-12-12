package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.result.WalletResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class GetWalletUseCase(
    private val economyRepository: EconomyRepository,
) {
    @Transactional(Transactional.TxType.SUPPORTS)
    fun execute(playerId: UUID): WalletResult = WalletResult(economyRepository.walletBalance(playerId))
}
