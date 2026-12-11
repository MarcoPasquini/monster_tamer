import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type {
	LocalSessionIndicator,
	TokenStore,
} from "@/features/auth/application/port/outbound/session-store";
import { AuthError } from "@/features/auth/domain/exception/auth-error";
import type { AuthSession } from "@/features/auth/domain/model/auth-session";
import { createAuthSession } from "@/features/auth/domain/model/auth-session";

interface Dependencies {
	gateway: AuthGateway;
	tokens: TokenStore;
	localSession: LocalSessionIndicator;
}

export function createRefreshAccessTokenUseCase({
	gateway,
	tokens,
	localSession,
}: Dependencies) {
	let pendingRefresh: Promise<AuthSession> | null = null;

	return async () => {
		if (pendingRefresh) {
			return pendingRefresh;
		}

		const current = tokens.get();
		if (!current) {
			throw new AuthError(
				"AUTHENTICATION_REQUIRED",
				"Sign in to establish an authenticated session.",
				401,
			);
		}

		pendingRefresh = gateway
			.refreshAccessToken(current.refreshToken, current.idToken)
			.then((tokenSet) => {
				const session = createAuthSession(tokenSet);
				tokens.save(session);
				return session;
			})
			.catch((error: unknown) => {
				if (
					error instanceof AuthError &&
					["INVALID_GRANT", "INVALID_CLIENT", "INVALID_CREDENTIALS"].includes(
						error.code,
					)
				) {
					tokens.clear();
					localSession.clear();
				}
				throw error;
			})
			.finally(() => {
				pendingRefresh = null;
			});

		return pendingRefresh;
	};
}
