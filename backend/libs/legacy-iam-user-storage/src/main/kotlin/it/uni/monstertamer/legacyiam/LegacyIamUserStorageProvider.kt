package it.uni.monstertamer.legacyiam

import org.keycloak.component.ComponentModel
import org.keycloak.credential.CredentialInput
import org.keycloak.credential.CredentialInputValidator
import org.keycloak.models.KeycloakSession
import org.keycloak.models.RealmModel
import org.keycloak.models.UserModel
import org.keycloak.models.credential.PasswordCredentialModel
import org.keycloak.storage.UserStorageProvider
import org.keycloak.storage.user.ImportedUserValidation
import org.keycloak.storage.user.UserLookupProvider
import org.mindrot.jbcrypt.BCrypt
import java.util.UUID

class LegacyIamUserStorageProvider(
    private val session: KeycloakSession,
    private val component: ComponentModel,
    private val accounts: LegacyAccountStore,
) : UserStorageProvider, UserLookupProvider, CredentialInputValidator, ImportedUserValidation {
    override fun getUserById(realm: RealmModel, id: String): UserModel? =
        runCatching { UUID.fromString(id) }.getOrNull()
            ?.let(accounts::findById)
            ?.let { LegacyUserAdapter(session, realm, it, component.id) }

    override fun getUserByUsername(realm: RealmModel, username: String): UserModel? =
        accounts.findByUsername(username)?.let { LegacyUserAdapter(session, realm, it, component.id) }

    override fun getUserByEmail(realm: RealmModel, email: String): UserModel? = null

    override fun supportsCredentialType(credentialType: String): Boolean =
        credentialType == PasswordCredentialModel.TYPE

    override fun isConfiguredFor(realm: RealmModel, user: UserModel, credentialType: String): Boolean =
        supportsCredentialType(credentialType) &&
            user.credentialManager().getStoredCredentialsByTypeStream(PasswordCredentialModel.TYPE).findAny().isEmpty &&
            legacyAccount(user) != null

    override fun isValid(realm: RealmModel, user: UserModel, input: CredentialInput): Boolean {
        if (!supportsCredentialType(input.type)) {
            return false
        }
        val account = legacyAccount(user) ?: return false
        if (!account.enabled || user.credentialManager().getStoredCredentialsByTypeStream(PasswordCredentialModel.TYPE).findAny().isPresent) {
            return false
        }
        val valid = BCrypt.checkpw(input.challengeResponse, account.passwordHash)
        if (valid) {
            user.addRequiredAction(UserModel.RequiredAction.UPDATE_PROFILE)
            user.addRequiredAction(UserModel.RequiredAction.UPDATE_PASSWORD)
            user.addRequiredAction(UserModel.RequiredAction.VERIFY_EMAIL)
            user.addRequiredAction(UserModel.RequiredAction.CONFIGURE_TOTP)
        }
        return valid
    }

    override fun validate(realm: RealmModel, user: UserModel): UserModel? {
        val account = legacyAccount(user) ?: return user
        user.isEnabled = account.enabled
        return user
    }

    private fun legacyAccount(user: UserModel): LegacyIamAccount? =
        runCatching { UUID.fromString(user.id) }.getOrNull()
            ?.let(accounts::findById)
            ?: accounts.findByUsername(user.username)

    override fun close() = Unit
}
