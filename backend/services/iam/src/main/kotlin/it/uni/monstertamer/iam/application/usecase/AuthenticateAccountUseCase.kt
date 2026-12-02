package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.InvalidCredentialsException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.AuthenticationSessionRepository
import it.uni.monstertamer.iam.application.port.outbound.OpaqueTokenGenerator
import it.uni.monstertamer.iam.application.port.outbound.PasswordHasher
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import it.uni.monstertamer.iam.application.port.outbound.TokenLifetimeProvider
import it.uni.monstertamer.iam.application.result.LoginResult
import it.uni.monstertamer.iam.domain.model.AuthenticationSession
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.iam.domain.model.Username
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class AuthenticateAccountUseCase(
    private val accountRepository: AccountRepository,
    private val sessionRepository: AuthenticationSessionRepository,
    private val passwordHasher: PasswordHasher,
    private val tokenGenerator: OpaqueTokenGenerator,
    private val tokenDigest: TokenDigest,
    private val timeProvider: TimeProvider,
    private val tokenLifetimeProvider: TokenLifetimeProvider,
) {
    @Transactional
    fun execute(rawUsername: String, password: String): LoginResult {
        val account = try {
            accountRepository.findByUsername(Username.parse(rawUsername))
        } catch (_: DomainValidationException) {
            null
        }
        if (account == null) {
            passwordHasher.dummyMatches(password)
            throw InvalidCredentialsException()
        }
        if (!account.canAuthenticate() || !passwordHasher.matches(password, account.passwordHash)) {
            throw InvalidCredentialsException()
        }
        val now = timeProvider.now()
        val lifetime = tokenLifetimeProvider.authenticationSessionLifetimeSeconds()
        val sessionToken = tokenGenerator.generate()
        sessionRepository.save(
            AuthenticationSession(
                id = UUID.randomUUID(),
                accountId = account.id,
                tokenHash = tokenDigest.digest(sessionToken),
                createdAt = now,
                expiresAt = now.plusSeconds(lifetime),
            ),
        )
        return LoginResult(sessionToken, now.plusSeconds(lifetime), lifetime)
    }
}
