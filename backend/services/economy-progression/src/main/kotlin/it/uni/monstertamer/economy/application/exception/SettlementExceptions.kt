package it.uni.monstertamer.economy.application.exception

class InvalidSettlementEventException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class SettlementConflictException(encounterId: String) :
    RuntimeException("A different settlement payload already exists for encounter $encounterId")

class CollectionSettlementRejectedException(val code: String) : RuntimeException(code)

class CollectionSettlementUnavailableException(cause: Throwable? = null) :
    RuntimeException("Collection settlement outcome is not yet known", cause)
