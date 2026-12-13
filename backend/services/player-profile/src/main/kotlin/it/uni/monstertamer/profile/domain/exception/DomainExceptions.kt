package it.uni.monstertamer.profile.domain.exception

class DomainValidationException(
    override val message: String,
    val field: String? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class DomainRuleException(
    val code: String,
    override val message: String,
) : RuntimeException(message)

class DomainConflictException(
    val code: String,
    override val message: String,
) : RuntimeException(message)

class DomainOwnershipException(
    override val message: String,
) : RuntimeException(message)
