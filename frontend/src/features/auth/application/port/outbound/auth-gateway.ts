import type { TokenSet } from "@/features/auth/domain/model/auth-session";
import type {
	Account,
	LoginCommand,
	RegisterAccountCommand,
} from "@/features/auth/domain/model/credentials";

export interface AuthGateway {
	register(command: RegisterAccountCommand): Promise<Account>;
	login(command: LoginCommand): Promise<void>;
	exchangeAuthorizationCode(code: string, verifier: string): Promise<TokenSet>;
	refreshAccessToken(refreshToken: string): Promise<TokenSet>;
	logout(refreshToken?: string): Promise<void>;
}
