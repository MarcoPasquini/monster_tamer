package it.uni.monstertamer.economy.application.exception

import java.util.UUID

class InvalidSettlementEventException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class InvalidEncounterIdException(val field: String = "encounterId") :
    RuntimeException("$field must be a canonical UUID")

class SettlementNotFoundException(encounterId: UUID) :
    RuntimeException("No settlement found for encounter $encounterId")

class SettlementOwnershipViolationException(encounterId: UUID) :
    RuntimeException("Settlement for encounter $encounterId does not belong to the authenticated player")

class SettlementConflictException(encounterId: String) :
    RuntimeException("A different settlement payload already exists for encounter $encounterId")

class CollectionSettlementRejectedException(val code: String) : RuntimeException(code)

class CollectionSettlementUnavailableException(cause: Throwable? = null) :
    RuntimeException("Collection settlement outcome is not yet known", cause)
