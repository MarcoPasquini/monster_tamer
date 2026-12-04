import {
	accountResponseSchema,
	tokenResponseSchema,
} from "@/features/auth/adapter/outbound/http/dto/auth-dto";
import {
	authRequest,
	type Fetcher,
} from "@/features/auth/adapter/outbound/http/http-client";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type { TokenSet } from "@/features/auth/domain/model/auth-session";
import type {
	LoginCommand,
	RegisterAccountCommand,
} from "@/features/auth/domain/model/credentials";

interface Config {
	baseUrl: string;
	clientId: string;
	redirectUri: string;
	scope: string;
	fetcher?: Fetcher;
}

export function createAuthHttpGateway(config: Config): AuthGateway {
	const fetcher = config.fetcher ?? fetch;

	const tokenRequest = async (
		parameters: URLSearchParams,
	): Promise<TokenSet> => {
		const response = await authRequest(
			fetcher,
			config.baseUrl,
			"/oauth2/token",
			{
				method: "POST",
				headers: { "Content-Type": "application/x-www-form-urlencoded" },
				body: parameters,
			},
		);
		const dto = tokenResponseSchema.parse(await response.json());
		return {
			accessToken: dto.access_token,
			refreshToken: dto.refresh_token,
			expiresIn: dto.expires_in,
			scope: dto.scope,
		};
	};

	return {
		async register(command: RegisterAccountCommand) {
			const response = await authRequest(
				fetcher,
				config.baseUrl,
				"/api/v1/auth/register",
				{
					method: "POST",
					headers: { "Content-Type": "application/json" },
					body: JSON.stringify(command),
				},
			);
			return accountResponseSchema.parse(await response.json());
		},

		async login(command: LoginCommand) {
			await authRequest(fetcher, config.baseUrl, "/api/v1/auth/login", {
				method: "POST",
				headers: { "Content-Type": "application/json" },
				body: JSON.stringify(command),
			});
		},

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

		refreshAccessToken(refreshToken: string) {
			return tokenRequest(
				new URLSearchParams({
					grant_type: "refresh_token",
					client_id: config.clientId,
					refresh_token: refreshToken,
					scope: config.scope,
				}),
			);
		},

		async logout(refreshToken?: string) {
			await authRequest(fetcher, config.baseUrl, "/api/v1/auth/logout", {
				method: "POST",
				headers: { "Content-Type": "application/json" },
				body: JSON.stringify(
					refreshToken ? { refresh_token: refreshToken } : {},
				),
			});
		},
	};
}
