package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.port.outbound.AuthenticationSessionRepository
import it.uni.monstertamer.iam.application.port.outbound.RefreshTokenRepository
import it.uni.monstertamer.iam.application.port.outbound.TimeProvider
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class LogoutAccountUseCase(
    private val sessionRepository: AuthenticationSessionRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val tokenDigest: TokenDigest,
    private val timeProvider: TimeProvider,
) {
    @Transactional
    fun execute(rawSessionToken: String?, rawRefreshToken: String?) {
        val now = timeProvider.now()
        val session = rawSessionToken?.takeIf { it.isNotBlank() }
            ?.let { sessionRepository.findByTokenHash(tokenDigest.digest(it)) }
        session?.let { sessionRepository.save(it.revoke(now)) }

        val refreshToken = rawRefreshToken?.takeIf { it.isNotBlank() }
            ?.let { refreshTokenRepository.findByTokenHashForUpdate(tokenDigest.digest(it)) }
        if (refreshToken != null && (session == null || refreshToken.accountId == session.accountId)) {
            refreshTokenRepository.revokeActiveFamily(refreshToken.familyId, now)
        }
    }
}
