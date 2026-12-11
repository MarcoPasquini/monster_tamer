package it.uni.monstertamer.collection.domain.exception

class DomainValidationException(
    message: String,
    val field: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class DomainRuleException(
    val code: String,
    val title: String,
    message: String,
) : RuntimeException(message)
