package it.uni.monstertamer.iam.domain.model

import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class UsernameTest {
    @Test
    fun `normalizes case and surrounding whitespace`() {
        assertEquals("player.one", Username.parse("  Player.One  ").value)
    }

    @Test
    fun `rejects invalid usernames`() {
        listOf("", "  ", "ab", "a".repeat(33), "white space", "slash/name", "éclair").forEach {
            assertThrows(DomainValidationException::class.java) { Username.parse(it) }
        }
    }
}
