package it.uni.monstertamer.history.domain.exception

class DomainValidationException(
    override val message: String,
    val field: String? = null,
) : RuntimeException(message)
