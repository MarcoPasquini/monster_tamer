package it.uni.monstertamer.economy.application.exception

class InvalidHealRequestException(
    val field: String,
) : RuntimeException("$field must be provided in a valid format")

class InvalidPotionTierException :
    RuntimeException("Potion tier must be BASE, PRO, or ULTRA")

class HealPurchaseRejectedException(
    val code: String,
) : RuntimeException(code)

class HealPurchaseRetryableException(
    cause: Throwable? = null,
) : RuntimeException("The purchase is still being processed; retry with the same Idempotency-Key", cause)
