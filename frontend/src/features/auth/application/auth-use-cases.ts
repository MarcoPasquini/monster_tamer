import type { AuthSession } from "@/features/auth/domain/model/auth-session";
import type { AuthorizationCallback } from "@/features/auth/domain/model/authorization";
import type {
	Account,
	LoginCommand,
	RegisterAccountCommand,
} from "@/features/auth/domain/model/credentials";

export type AuthorizationCompletion =
	| {
			status: "authorized";
			session: AuthSession;
			returnTo: string;
	  }
	| {
			status: "authentication-required";
			returnTo: string;
	  };

export interface AuthUseCases {
	registerAccount(command: RegisterAccountCommand): Promise<Account>;
	loginAccount(command: LoginCommand, returnTo?: string): Promise<void>;
	beginAuthorization(returnTo?: string): Promise<void>;
	completeAuthorization(
		callback: AuthorizationCallback,
	): Promise<AuthorizationCompletion>;
	refreshAccessToken(): Promise<AuthSession>;
	logoutAccount(): Promise<void>;
	getValidSession(): Promise<AuthSession | null>;
	getSession(): AuthSession | null;
	subscribe(listener: () => void): () => void;
	hasLocalSession(): boolean;
}
