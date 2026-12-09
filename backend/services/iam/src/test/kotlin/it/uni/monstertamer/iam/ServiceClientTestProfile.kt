package it.uni.monstertamer.iam

import io.quarkus.elytron.security.common.BcryptUtil
import io.quarkus.test.junit.QuarkusTestProfile

class ServiceClientTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf(
        "iam.service-clients.clients.economy-progression.secret-hash" to BcryptUtil.bcryptHash(TEST_SECRET),
        "iam.service-clients.clients.economy-progression.audience" to "collection-team-internal",
        "iam.service-clients.clients.economy-progression.scopes" to
            "collection:read,collection:write,encounter-consequences:apply,roster:read",
    )

    companion object {
        const val TEST_SECRET = "test-only-economy-client-secret"
    }
}
