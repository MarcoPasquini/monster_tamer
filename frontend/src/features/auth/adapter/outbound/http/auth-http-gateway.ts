import { tokenResponseSchema } from "@/features/auth/adapter/outbound/http/dto/auth-dto";
import {
	authRequest,
	type Fetcher,
} from "@/features/auth/adapter/outbound/http/http-client";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import { AuthError } from "@/features/auth/domain/exception/auth-error";
import type { TokenSet } from "@/features/auth/domain/model/auth-session";

interface Config {
	baseUrl: string;
	realm: string;
	clientId: string;
	redirectUri: string;
	scope: string;
	fetcher?: Fetcher;
}

export function createAuthHttpGateway(config: Config): AuthGateway {
	const fetcher = config.fetcher ?? fetch;
	const tokenEndpoint = `${config.baseUrl}/realms/${config.realm}/protocol/openid-connect/token`;

	const tokenRequest = async (
		parameters: URLSearchParams,
		currentIdToken?: string,
	): Promise<TokenSet> => {
		const response = await authRequest(fetcher, "", tokenEndpoint, {
			method: "POST",
			headers: { "Content-Type": "application/x-www-form-urlencoded" },
			body: parameters,
		});
		const dto = tokenResponseSchema.parse(await response.json());
		const idToken = dto.id_token ?? currentIdToken;
		if (!idToken) {
			throw new AuthError(
				"ID_TOKEN_MISSING",
				"The identity provider did not return an ID token.",
			);
		}
		return {
			accessToken: dto.access_token,
			refreshToken: dto.refresh_token,
			idToken,
			expiresIn: dto.expires_in,
			scope: dto.scope,
		};
	};

	return {
		exchangeAuthorizationCode(code: string, verifier: string) {
			return tokenRequest(
				new URLSearchParams({
					grant_type: "authorization_code",
					client_id: config.clientId,
					code,
					redirect_uri: config.redirectUri,
					code_verifier: verifier,
				}),
			);
		},

		refreshAccessToken(refreshToken: string, idToken: string) {
			return tokenRequest(
				new URLSearchParams({
					grant_type: "refresh_token",
					client_id: config.clientId,
					refresh_token: refreshToken,
					scope: config.scope,
				}),
				idToken,
			);
		},
	};
}
