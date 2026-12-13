package it.uni.monstertamer.iam.application.usecase

import it.uni.monstertamer.iam.application.exception.AccountNotFoundException
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.result.AccountResult
import it.uni.monstertamer.iam.application.result.AccountSearchResult
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import jakarta.enterprise.context.ApplicationScoped
import java.util.Locale
import java.util.UUID

@ApplicationScoped
class SearchAccountsUseCase(
    private val accountRepository: AccountRepository,
) {
    fun execute(
        rawQuery: String?,
        excludeAccountId: UUID? = null,
        limit: Int? = null,
    ): AccountSearchResult {
        val normalizedQuery = rawQuery?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalizedQuery.length !in MIN_QUERY_LENGTH..MAX_QUERY_LENGTH) {
            throw DomainValidationException(
                "query",
                "Search query must be between $MIN_QUERY_LENGTH and $MAX_QUERY_LENGTH characters",
            )
        }
        val effectiveLimit = limit ?: DEFAULT_LIMIT
        if (effectiveLimit !in 1..MAX_LIMIT) {
            throw DomainValidationException("limit", "limit must be between 1 and $MAX_LIMIT")
        }

        val matches = accountRepository.searchActiveByUsername(normalizedQuery, excludeAccountId, effectiveLimit)
        val totalCount = accountRepository.countActiveByUsername(normalizedQuery, excludeAccountId)
        return AccountSearchResult(
            accounts = matches.map { AccountResult(it.id, it.username.value) },
            totalCount = totalCount,
        )
    }

    companion object {
        private const val MIN_QUERY_LENGTH = 2
        private const val MAX_QUERY_LENGTH = 32
        private const val DEFAULT_LIMIT = 20
        private const val MAX_LIMIT = 50
    }
}

@ApplicationScoped
class GetActiveAccountUseCase(
    private val accountRepository: AccountRepository,
) {
    fun execute(accountId: UUID): AccountResult {
        val account = accountRepository.findActiveById(accountId) ?: throw AccountNotFoundException()
        return AccountResult(account.id, account.username.value)
    }
}

@ApplicationScoped
class ResolveActiveAccountsUseCase(
    private val accountRepository: AccountRepository,
) {
    fun execute(accountIds: Collection<UUID>): List<AccountResult> {
        val uniqueIds = accountIds.distinct()
        if (uniqueIds.size > MAX_BATCH_SIZE) {
            throw DomainValidationException(
                "accountIds",
                "At most $MAX_BATCH_SIZE accountIds may be requested at once",
            )
        }
        if (uniqueIds.isEmpty()) {
            return emptyList()
        }
        return accountRepository.findActiveByIds(uniqueIds)
            .map { AccountResult(it.id, it.username.value) }
    }

    companion object {
        private const val MAX_BATCH_SIZE = 200
    }
}
