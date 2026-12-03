import type { AuthSession } from "@/features/auth/domain/model/auth-session";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";

export interface TokenStore {
	get(): AuthSession | null;
	save(session: AuthSession): void;
	clear(): void;
	subscribe(listener: () => void): () => void;
}

export interface AuthorizationTransactionStore {
	get(): AuthorizationTransaction | null;
	save(transaction: AuthorizationTransaction): void;
	clear(): void;
}

export interface LocalSessionIndicator {
	has(): boolean;
	mark(): void;
	clear(): void;
}
