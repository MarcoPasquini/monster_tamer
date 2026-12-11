import type {
	AuthorizationRedirector,
	AuthorizationTransactionGenerator,
} from "@/features/auth/application/port/outbound/authorization-ports";
import type { AuthorizationTransactionStore } from "@/features/auth/application/port/outbound/session-store";

interface Dependencies {
	generator: AuthorizationTransactionGenerator;
	transactions: AuthorizationTransactionStore;
	redirector: AuthorizationRedirector;
}

export function createBeginAuthorizationUseCase({
	generator,
	transactions,
	redirector,
}: Dependencies) {
	return async (returnTo = "/", silent = false) => {
		const transaction = await generator.create(returnTo);
		transactions.save(transaction);
		redirector.redirect(transaction, silent);
	};
}
