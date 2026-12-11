import type { AuthorizationCompletion } from "@/features/auth/application/auth-use-cases";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
	TokenStore,
} from "@/features/auth/application/port/outbound/session-store";
import { AuthError } from "@/features/auth/domain/exception/auth-error";
import { createAuthSession } from "@/features/auth/domain/model/auth-session";
import {
	type AuthorizationCallback,
	authorizationCallbackSchema,
} from "@/features/auth/domain/model/authorization";

const TRANSACTION_MAX_AGE_MS = 10 * 60 * 1000;

interface Dependencies {
	gateway: AuthGateway;
	transactions: AuthorizationTransactionStore;
	tokens: TokenStore;
	localSession: LocalSessionIndicator;
}

export function createCompleteAuthorizationUseCase({
	gateway,
	transactions,
	tokens,
	localSession,
}: Dependencies) {
	return async (
		input: AuthorizationCallback,
	): Promise<AuthorizationCompletion> => {
		const callback = authorizationCallbackSchema.parse(input);
		const transaction = transactions.get();

		if (
			!transaction ||
			Date.now() - transaction.createdAt > TRANSACTION_MAX_AGE_MS
		) {
			throw new AuthError(
				"AUTHORIZATION_TRANSACTION_MISSING",
				"The authorization attempt has expired. Return to sign in and try again.",
			);
		}
		if (!callback.state || callback.state !== transaction.state) {
			throw new AuthError(
				"INVALID_AUTHORIZATION_STATE",
				"The authorization response could not be verified. Return to sign in and try again.",
			);
		}

		transactions.clear();
		if (
			callback.error &&
			["login_required", "interaction_required", "consent_required"].includes(
				callback.error,
			)
		) {
			tokens.clear();
			localSession.clear();
			return {
				status: "authentication-required",
				returnTo: transaction.returnTo,
			};
		}
		if (callback.error) {
			throw new AuthError(
				callback.error.toUpperCase(),
				callback.error_description ?? "Authorization was not completed.",
			);
		}
		if (!callback.code) {
			throw new AuthError(
				"AUTHORIZATION_CODE_MISSING",
				"The authorization response did not include a code.",
			);
		}

		const tokenSet = await gateway.exchangeAuthorizationCode(
			callback.code,
			transaction.verifier,
		);
		const session = createAuthSession(tokenSet, Date.now(), transaction.nonce);
		tokens.save(session);
		localSession.mark();

		return { status: "authorized", session, returnTo: transaction.returnTo };
	};
}
