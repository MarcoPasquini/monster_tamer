package it.uni.monstertamer.legacyiam

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.keycloak.component.ComponentModel
import org.keycloak.credential.CredentialInput
import org.keycloak.models.RealmModel
import org.keycloak.models.SubjectCredentialManager
import org.keycloak.models.UserModel
import org.keycloak.models.UserProvider
import org.keycloak.models.credential.PasswordCredentialModel
import org.mindrot.jbcrypt.BCrypt
import java.lang.reflect.Proxy
import java.util.UUID

class LegacyIamUserStorageProviderTest {
    private val account = LegacyIamAccount(
        id = UUID.fromString("4f2ee126-012e-4ae3-a2ca-1d3c546c84f6"),
        username = "legacy.user",
        passwordHash = BCrypt.hashpw("correct-horse", BCrypt.gensalt(4)),
        enabled = true,
    )
    private val store = object : LegacyAccountStore {
        override fun findById(id: UUID): LegacyIamAccount? = account.takeIf { it.id == id }

        override fun findByUsername(username: String): LegacyIamAccount? =
            account.takeIf { it.username == username }
    }
    private val importedUser = legacyUser()
    private val localUsers = proxy<UserProvider> { method, _ ->
        if (method == "addUser") importedUser else null
    }
    private val provider = LegacyIamUserStorageProvider(
        ComponentModel().apply { id = "legacy-iam-component" },
        store,
        localUsers,
    )

    @Test
    fun `imports the legacy UUID and migration actions`() {
        val user = provider.getUserByUsername(proxy(), account.username)

        assertEquals(account.id.toString(), user?.id)
        assertEquals(account.username, user?.username)
        assertEquals("legacy-iam-component", user?.federationLink)
        assertEquals(null, user?.email)
        assertTrue(user?.requiredActionsStream?.toList()?.containsAll(
            listOf(
                UserModel.RequiredAction.UPDATE_PROFILE.name,
                UserModel.RequiredAction.UPDATE_PASSWORD.name,
                UserModel.RequiredAction.VERIFY_EMAIL.name,
                UserModel.RequiredAction.CONFIGURE_TOTP.name,
            ),
        ) == true)
    }

    @Test
    fun `accepts the existing bcrypt password and requires migration actions`() {
        val actions = mutableListOf<String>()
        val user = legacyUser(actions = actions)

        assertTrue(provider.isValid(proxy<RealmModel>(), user, passwordInput("correct-horse")))
        assertTrue(actions.contains(UserModel.RequiredAction.UPDATE_PASSWORD.name))
        assertTrue(actions.contains(UserModel.RequiredAction.VERIFY_EMAIL.name))
    }

    @Test
    fun `rejects an incorrect legacy password`() {
        assertFalse(provider.isValid(proxy<RealmModel>(), legacyUser(), passwordInput("incorrect-password")))
    }

    private fun legacyUser(actions: MutableList<String> = mutableListOf()): UserModel {
        val credentials = proxy<SubjectCredentialManager> { method, _ ->
            if (method == "getStoredCredentialsByTypeStream") java.util.stream.Stream.empty<org.keycloak.credential.CredentialModel>() else null
        }
        return proxy<UserModel> { method, arguments ->
            when (method) {
                "getId" -> account.id.toString()
                "getUsername" -> account.username
                "getRequiredActionsStream" -> actions.stream()
                "getFederationLink" -> "legacy-iam-component"
                "isEnabled" -> true
                "credentialManager" -> credentials
                "addRequiredAction" -> {
                    when (val action = arguments?.firstOrNull()) {
                        is String -> actions += action
                        is UserModel.RequiredAction -> actions += action.name
                    }
                    null
                }
                else -> null
            }
        }
    }

    private fun passwordInput(password: String) = proxy<CredentialInput> { method, _ ->
        when (method) {
            "getType" -> PasswordCredentialModel.TYPE
            "getChallengeResponse" -> password
            else -> null
        }
    }

    private inline fun <reified T> proxy(
        crossinline handler: (String, Array<Any?>?) -> Any? = { _, _ -> null },
    ): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, method, arguments -> handler(method.name, arguments) } as T
}
