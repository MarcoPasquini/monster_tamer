package it.uni.monstertamer.iam.adapter.outbound.security

import io.quarkus.elytron.security.common.BcryptUtil
import it.uni.monstertamer.iam.application.port.outbound.PasswordHasher
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class BcryptPasswordHasher : PasswordHasher {
    private val dummyHash by lazy { BcryptUtil.bcryptHash("invalid-dummy-password") }

    override fun hash(password: String): String = BcryptUtil.bcryptHash(password)

    override fun matches(password: String, hash: String): Boolean = BcryptUtil.matches(password, hash)

    override fun dummyMatches(password: String) {
        BcryptUtil.matches(password, dummyHash)
    }
}
