package it.uni.monstertamer.economy.application.exception

class InvalidIdempotencyKeyException :
    RuntimeException("Idempotency-Key must contain 1 to 128 valid characters")

class IdempotencyKeyReusedException :
    RuntimeException("The Idempotency-Key was already used for a different request")
