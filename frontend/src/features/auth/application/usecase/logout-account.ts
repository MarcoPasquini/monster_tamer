import type { AuthorizationRedirector } from "@/features/auth/application/port/outbound/authorization-ports";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
	TokenStore,
} from "@/features/auth/application/port/outbound/session-store";

interface Dependencies {
	redirector: AuthorizationRedirector;
	tokens: TokenStore;
	transactions: AuthorizationTransactionStore;
	localSession: LocalSessionIndicator;
}

export function createLogoutAccountUseCase({
	redirector,
	tokens,
	transactions,
	localSession,
}: Dependencies) {
	return async () => {
		const idToken = tokens.get()?.idToken;
		tokens.clear();
		transactions.clear();
		localSession.clear();
		redirector.logout(idToken);
	};
}
