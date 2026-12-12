package it.uni.monstertamer.economy.application.exception

class InvalidUpgradeRequestException(
    val field: String,
) : RuntimeException("$field must be provided in a valid format")

class UpgradePurchaseRejectedException(
    val code: String,
) : RuntimeException(code)

class UpgradePurchaseRetryableException(
    cause: Throwable? = null,
) : RuntimeException("The level-up purchase is still processing; retry with the same Idempotency-Key", cause)

class UpgradeQuoteConflictException(
    val code: String,
) : RuntimeException(code)

class UpgradePurchaseInProgressException :
    RuntimeException("A level-up purchase for this monster is already in progress")

class UpgradeQuoteUnavailableException(
    cause: Throwable? = null,
) : RuntimeException("The level-up quote is temporarily unavailable", cause)
