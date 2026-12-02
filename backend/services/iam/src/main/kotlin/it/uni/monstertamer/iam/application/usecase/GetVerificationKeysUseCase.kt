package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.port.outbound.VerificationKeyProvider
import it.uni.monstertamer.iam.application.result.PublicJsonWebKey
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class GetVerificationKeysUseCase(
    private val verificationKeyProvider: VerificationKeyProvider,
) {
    fun execute(): PublicJsonWebKey = verificationKeyProvider.currentKey()
}
