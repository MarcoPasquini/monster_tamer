package it.uni.monstertamer.iam.domain.model

import it.uni.monstertamer.iam.domain.exception.DomainValidationException

@JvmInline
value class OAuthScopes private constructor(val values: Set<String>) {
    fun asString(): String = values.joinToString(" ")

    fun containsAll(other: OAuthScopes): Boolean = values.containsAll(other.values)

    companion object {
        fun parse(raw: String): OAuthScopes {
            val values = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (values.isEmpty() || values.any { scope -> scope.any { it == '"' || it == '\\' || it.code !in 0x21..0x7e } }) {
                throw DomainValidationException("Scope must contain valid OAuth scope tokens", "scope")
            }
            return OAuthScopes(values.toSet())
        }
    }
}
