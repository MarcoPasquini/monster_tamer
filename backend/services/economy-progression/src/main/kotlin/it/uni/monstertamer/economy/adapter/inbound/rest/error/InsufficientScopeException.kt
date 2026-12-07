package it.uni.monstertamer.economy.adapter.inbound.rest.error

class InsufficientScopeException(
    val requiredScope: String,
) : RuntimeException("The access token does not contain the $requiredScope scope")
