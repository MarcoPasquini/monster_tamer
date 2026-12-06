package it.uni.monstertamer.encounter.adapter.outbound.random

import it.uni.monstertamer.encounter.application.port.outbound.RandomSource
import jakarta.enterprise.context.ApplicationScoped
import java.security.SecureRandom

@ApplicationScoped
class SecureRandomAdapter : RandomSource {
    private val secureRandom = SecureRandom()

    override fun nextInt(bound: Int): Int {
        require(bound > 0) { "Random bound must be positive, was $bound" }
        return secureRandom.nextInt(bound)
    }
}
