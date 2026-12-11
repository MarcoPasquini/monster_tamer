import type { TokenSet } from "@/features/auth/domain/model/auth-session";

export interface AuthGateway {
	exchangeAuthorizationCode(code: string, verifier: string): Promise<TokenSet>;
	refreshAccessToken(refreshToken: string, idToken: string): Promise<TokenSet>;
}
