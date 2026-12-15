package it.uni.monstertamer.bff.domain.exception

/**
 * Raised when a BFF query parameter fails syntactic or structural validation.
 */
class BffValidationException(
    val field: String,
    override val message: String,
) : RuntimeException(message)
