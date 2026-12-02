package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.UsernameAlreadyExistsException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.PasswordHasher
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.result.AccountResult
import it.uni.monstertamer.iam.domain.model.Account
import it.uni.monstertamer.iam.domain.model.AccountStatus
import it.uni.monstertamer.iam.domain.model.Username
import it.uni.monstertamer.iam.domain.policy.PasswordPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class RegisterAccountUseCase(
    private val accountRepository: AccountRepository,
    private val passwordHasher: PasswordHasher,
    private val timeProvider: TimeProvider,
) {
    @Transactional
    fun execute(username: String, password: String): AccountResult {
        val normalizedUsername = Username.parse(username)
        PasswordPolicy.validate(password)
        if (accountRepository.findByUsername(normalizedUsername) != null) {
            throw UsernameAlreadyExistsException()
        }
        val now = timeProvider.now()
        val account = Account(
            id = UUID.randomUUID(),
            username = normalizedUsername,
            passwordHash = passwordHasher.hash(password),
            status = AccountStatus.ACTIVE,
            createdAt = now,
            updatedAt = now,
        )
        accountRepository.save(account)
        return AccountResult(account.id, account.username.value)
    }
}
