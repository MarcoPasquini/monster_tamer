package it.uni.monstertamer.history

import io.quarkus.test.junit.QuarkusTestProfile

open class EncounterHistoryTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        TestJwtTokens.ensureTestKeys()
        return mapOf(
            "mp.jwt.verify.publickey" to System.getProperty(TestJwtTokens.PUBLIC_KEY_PROPERTY),
            "mp.jwt.verify.issuer" to "https://iam.test",
            "mp.jwt.verify.audiences" to "monster-tamer-api",
            "history.rabbitmq.consumer-enabled" to "false",
            "history.rabbitmq.password" to "test-only-password",
        )
    }
}
