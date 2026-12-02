package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.port.outbound.AuthorizationServerMetadataProvider
import it.uni.monstertamer.iam.application.result.AuthorizationServerMetadataResult
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class GetAuthorizationServerMetadataUseCase(
    private val metadataProvider: AuthorizationServerMetadataProvider,
) {
    fun execute(): AuthorizationServerMetadataResult = metadataProvider.metadata()
}
