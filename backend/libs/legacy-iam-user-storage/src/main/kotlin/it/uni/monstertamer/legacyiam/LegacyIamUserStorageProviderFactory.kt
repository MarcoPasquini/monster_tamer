package it.uni.monstertamer.legacyiam

import org.keycloak.component.ComponentModel
import org.keycloak.models.KeycloakSession
import org.keycloak.storage.UserStoragePrivateUtil
import org.keycloak.storage.UserStorageProviderFactory

class LegacyIamUserStorageProviderFactory : UserStorageProviderFactory<LegacyIamUserStorageProvider> {
    override fun create(session: KeycloakSession, model: ComponentModel): LegacyIamUserStorageProvider =
        LegacyIamUserStorageProvider(
            model,
            JdbcLegacyAccountStore(),
            UserStoragePrivateUtil.userLocalStorage(session),
        )

    override fun getId(): String = "legacy-iam"
}
