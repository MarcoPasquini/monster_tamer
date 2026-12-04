import { BrowserAuthorizationRedirector } from "@/features/auth/adapter/outbound/browser/browser-authorization-redirector";
import { PkceAuthorizationTransactionGenerator } from "@/features/auth/adapter/outbound/crypto/pkce-authorization";
import { createAuthHttpGateway } from "@/features/auth/adapter/outbound/http/auth-http-gateway";
import {
	BrowserAuthorizationTransactionStore,
	BrowserLocalSessionIndicator,
} from "@/features/auth/adapter/outbound/storage/browser-session-store";
import { MemoryTokenStore } from "@/features/auth/adapter/outbound/storage/memory-token-store";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { createBeginAuthorizationUseCase } from "@/features/auth/application/usecase/begin-authorization";
import { createCompleteAuthorizationUseCase } from "@/features/auth/application/usecase/complete-authorization";
import { createGetValidSessionUseCase } from "@/features/auth/application/usecase/get-valid-session";
import { createLoginAccountUseCase } from "@/features/auth/application/usecase/login-account";
import { createLogoutAccountUseCase } from "@/features/auth/application/usecase/logout-account";
import { createRefreshAccessTokenUseCase } from "@/features/auth/application/usecase/refresh-access-token";
import { createRegisterAccountUseCase } from "@/features/auth/application/usecase/register-account";

function normalizeBaseUrl(value: string | undefined) {
	return value?.replace(/\/$/, "") ?? "";
}

export function createAuthUseCases(): AuthUseCases {
	const baseUrl = normalizeBaseUrl(import.meta.env.VITE_API_BASE_URL);
	const clientId = import.meta.env.VITE_OAUTH_CLIENT_ID ?? "monster-tamer-web";
	const redirectUri =
		import.meta.env.VITE_OAUTH_REDIRECT_URI ??
		`${window.location.origin}/auth/callback`;
	const scope = import.meta.env.VITE_OAUTH_SCOPE ?? "game:read game:write";

	const gateway = createAuthHttpGateway({
		baseUrl,
		clientId,
		redirectUri,
		scope,
	});
	const tokens = new MemoryTokenStore();
	const transactions = new BrowserAuthorizationTransactionStore();
	const localSession = new BrowserLocalSessionIndicator();
	const generator = new PkceAuthorizationTransactionGenerator();
	const redirector = new BrowserAuthorizationRedirector({
		baseUrl,
		clientId,
		redirectUri,
		scope,
	});

	const beginAuthorization = createBeginAuthorizationUseCase({
		generator,
		transactions,
		redirector,
	});
	const refreshAccessToken = createRefreshAccessTokenUseCase({
		gateway,
		tokens,
		localSession,
	});

	return {
		registerAccount: createRegisterAccountUseCase(gateway),
		loginAccount: createLoginAccountUseCase({
			gateway,
			localSession,
			beginAuthorization,
		}),
		beginAuthorization,
		completeAuthorization: createCompleteAuthorizationUseCase({
			gateway,
			transactions,
			tokens,
			localSession,
		}),
		refreshAccessToken,
		logoutAccount: createLogoutAccountUseCase({
			gateway,
			tokens,
			transactions,
			localSession,
		}),
		getValidSession: createGetValidSessionUseCase({
			tokens,
			refreshAccessToken,
		}),
		getSession: () => tokens.get(),
		subscribe: tokens.subscribe,
		hasLocalSession: () => localSession.has(),
	};
}

export const authUseCases = createAuthUseCases();
