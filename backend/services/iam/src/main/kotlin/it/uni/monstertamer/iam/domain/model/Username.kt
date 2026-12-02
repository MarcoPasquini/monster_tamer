package it.uni.monstertamer.iam.domain.model

import it.uni.monstertamer.iam.domain.exception.DomainValidationException

@JvmInline
value class Username private constructor(val value: String) {
    companion object {
        private val VALID_VALUE = Regex("[a-z0-9._-]{3,32}")

        fun parse(raw: String): Username {
            val normalized = raw.trim().lowercase()
            if (!VALID_VALUE.matches(normalized)) {
                throw DomainValidationException(
                    "Username must be 3-32 characters and contain only lowercase letters, digits, dots, underscores, or hyphens",
                    "username",
                )
            }
            return Username(normalized)
        }
    }
}
