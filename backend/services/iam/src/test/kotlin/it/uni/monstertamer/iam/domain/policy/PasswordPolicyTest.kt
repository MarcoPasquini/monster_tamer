package it.uni.monstertamer.iam.domain.policy

import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PasswordPolicyTest {
    @Test
    fun `accepts passwords within character and byte limits`() {
        assertDoesNotThrow { PasswordPolicy.validate("correct-horse") }
        assertDoesNotThrow { PasswordPolicy.validate("a".repeat(72)) }
    }

    @Test
    fun `rejects short long and oversized utf8 passwords`() {
        listOf("short", "a".repeat(73), "à".repeat(40)).forEach {
            assertThrows(DomainValidationException::class.java) { PasswordPolicy.validate(it) }
        }
    }
}
