package it.uni.monstertamer.legacyiam

import org.keycloak.component.ComponentModel
import org.keycloak.credential.UserCredentialManager
import org.keycloak.models.KeycloakSession
import org.keycloak.models.RealmModel
import org.keycloak.models.SubjectCredentialManager
import org.keycloak.models.UserModel
import org.keycloak.storage.adapter.AbstractInMemoryUserAdapter

class LegacyUserAdapter(
    session: KeycloakSession,
    realm: RealmModel,
    private val account: LegacyIamAccount,
    federationLink: String,
) : AbstractInMemoryUserAdapter(session, realm, account.id.toString()) {
    private var username = account.username
    private var email: String? = null

    init {
        setFederationLink(federationLink)
        addRequiredAction(UserModel.RequiredAction.UPDATE_PROFILE)
        addRequiredAction(UserModel.RequiredAction.UPDATE_PASSWORD)
        addRequiredAction(UserModel.RequiredAction.VERIFY_EMAIL)
        addRequiredAction(UserModel.RequiredAction.CONFIGURE_TOTP)
    }

    override fun getUsername(): String = username

    override fun setUsername(username: String) {
        this.username = username
    }

    override fun isEnabled(): Boolean = account.enabled

    override fun setEnabled(enabled: Boolean) = Unit

    override fun getEmail(): String? = email

    override fun setEmail(email: String?) {
        this.email = email
    }

    override fun isEmailVerified(): Boolean = false

    override fun credentialManager(): SubjectCredentialManager = UserCredentialManager(session, realm, this)
}
