import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
	TokenStore,
} from "@/features/auth/application/port/outbound/session-store";

interface Dependencies {
	gateway: AuthGateway;
	tokens: TokenStore;
	transactions: AuthorizationTransactionStore;
	localSession: LocalSessionIndicator;
}

export function createLogoutAccountUseCase({
	gateway,
	tokens,
	transactions,
	localSession,
}: Dependencies) {
	return async () => {
		await gateway.logout(tokens.get()?.refreshToken);
		tokens.clear();
		transactions.clear();
		localSession.clear();
	};
}
