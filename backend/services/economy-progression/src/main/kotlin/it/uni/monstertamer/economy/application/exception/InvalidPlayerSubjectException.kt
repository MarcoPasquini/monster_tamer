package it.uni.monstertamer.economy.application.exception

class InvalidPlayerSubjectException(cause: Throwable? = null) :
    RuntimeException("The authenticated subject is not a valid player identifier", cause)
