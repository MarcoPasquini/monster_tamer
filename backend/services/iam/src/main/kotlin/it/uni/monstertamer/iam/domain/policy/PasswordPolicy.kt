package it.uni.monstertamer.iam.domain.policy

import it.uni.monstertamer.iam.domain.exception.DomainValidationException

object PasswordPolicy {
    fun validate(password: String) {
        if (password.length !in 12..72 || password.toByteArray(Charsets.UTF_8).size > 72) {
            throw DomainValidationException(
                "Password must contain 12-72 characters and at most 72 UTF-8 bytes",
                "password",
            )
        }
    }
}
