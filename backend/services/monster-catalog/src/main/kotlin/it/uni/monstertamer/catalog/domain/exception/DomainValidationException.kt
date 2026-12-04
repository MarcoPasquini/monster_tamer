package it.uni.monstertamer.catalog.domain.exception

class DomainValidationException(
    message: String,
    val field: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
