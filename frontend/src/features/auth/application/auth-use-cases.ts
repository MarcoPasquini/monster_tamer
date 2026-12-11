import type { AuthSession } from "@/features/auth/domain/model/auth-session";
import type { AuthorizationCallback } from "@/features/auth/domain/model/authorization";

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
	beginAuthorization(returnTo?: string, silent?: boolean): Promise<void>;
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
