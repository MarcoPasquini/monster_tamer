import type { TokenStore } from "@/features/auth/application/port/outbound/session-store";
import type { createRefreshAccessTokenUseCase } from "@/features/auth/application/usecase/refresh-access-token";

const EXPIRY_MARGIN_MS = 30_000;

interface Dependencies {
	tokens: TokenStore;
	refreshAccessToken: ReturnType<typeof createRefreshAccessTokenUseCase>;
	now?: () => number;
}

export function createGetValidSessionUseCase({
	tokens,
	refreshAccessToken,
	now = Date.now,
}: Dependencies) {
	return async () => {
		const session = tokens.get();
		if (!session) {
			return null;
		}
		if (session.expiresAt > now() + EXPIRY_MARGIN_MS) {
			return session;
		}
		return refreshAccessToken();
	};
}
