package it.uni.monstertamer.iam.domain.exception

class DomainValidationException(
    override val message: String,
    val field: String? = null,
) : RuntimeException(message)
