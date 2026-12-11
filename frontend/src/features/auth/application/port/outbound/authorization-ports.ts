import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";

export interface AuthorizationTransactionGenerator {
	create(returnTo: string): Promise<AuthorizationTransaction>;
}

export interface AuthorizationRedirector {
	redirect(transaction: AuthorizationTransaction, silent?: boolean): void;
	logout(idToken?: string): void;
}
