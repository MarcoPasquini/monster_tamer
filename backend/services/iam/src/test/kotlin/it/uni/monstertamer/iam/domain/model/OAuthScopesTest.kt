package it.uni.monstertamer.iam.domain.model

import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OAuthScopesTest {
    @Test
    fun `parses deduplicates and compares scopes`() {
        val original = OAuthScopes.parse("game:read game:write game:read")
        assertEquals("game:read game:write", original.asString())
        assertTrue(original.containsAll(OAuthScopes.parse("game:read")))
        assertFalse(original.containsAll(OAuthScopes.parse("admin:write")))
    }

    @Test
    fun `rejects missing and malformed scopes`() {
        listOf("", " ", "bad\"scope", "bad\\scope").forEach {
            assertThrows(DomainValidationException::class.java) { OAuthScopes.parse(it) }
        }
    }
}
