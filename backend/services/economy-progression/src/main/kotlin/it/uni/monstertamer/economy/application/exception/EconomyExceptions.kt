package it.uni.monstertamer.economy.application.exception

class InvalidIdempotencyKeyException :
    RuntimeException("Idempotency-Key must contain 1 to 128 valid characters")

class InvalidWalletInitializationRequestException(
    val field: String,
    message: String,
) : RuntimeException(message)

class IdempotencyKeyReusedException :
    RuntimeException("The Idempotency-Key was already used for a different request")

class CollectionPurchaseRejectedException(
    val status: Int,
    val code: String,
) : RuntimeException("Collection rejected the purchase request with HTTP $status ($code)")

class CollectionUnavailableException(
    cause: Throwable? = null,
) : RuntimeException("Collection is temporarily unavailable", cause)
