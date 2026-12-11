import { describe, expect, it } from "bun:test";
import { createAuthHttpGateway } from "./auth-http-gateway";
import type { Fetcher } from "./http-client";

const config = {
	baseUrl: "https://keycloak.test",
	realm: "monster-tamer",
	clientId: "monster-tamer-web",
	redirectUri: "http://localhost:3000/auth/callback",
	scope: "openid game:read game:write",
};

function tokenResponse(includeIdToken = true) {
	return new Response(
		JSON.stringify({
			access_token: "access-token",
			token_type: "Bearer",
			expires_in: 900,
			refresh_token: "refresh-token",
			id_token: includeIdToken ? "id-token" : undefined,
			scope: "openid game:read game:write",
		}),
		{ status: 200, headers: { "Content-Type": "application/json" } },
	);
}

describe("HTTP auth gateway", () => {
	it("exchanges an authorization code at the Keycloak realm endpoint", async () => {
		let requestedUrl = "";
		let body = "";
		const fetcher: Fetcher = async (input, init) => {
			requestedUrl = String(input);
			body = String(init?.body);
			return tokenResponse();
		};
		const gateway = createAuthHttpGateway({ ...config, fetcher });
		const tokens = await gateway.exchangeAuthorizationCode("code", "verifier");

		expect(tokens).toEqual({
			accessToken: "access-token",
			refreshToken: "refresh-token",
			idToken: "id-token",
			expiresIn: 900,
			scope: "openid game:read game:write",
		});
		expect(requestedUrl).toBe(
			"https://keycloak.test/realms/monster-tamer/protocol/openid-connect/token",
		);
		const parameters = new URLSearchParams(body);
		expect(parameters.get("grant_type")).toBe("authorization_code");
		expect(parameters.get("code_verifier")).toBe("verifier");
		expect(parameters.get("redirect_uri")).toBe(config.redirectUri);
	});

	it("retains the current ID token when refresh omits a replacement", async () => {
		const gateway = createAuthHttpGateway({
			...config,
			fetcher: async () => tokenResponse(false),
		});

		const tokens = await gateway.refreshAccessToken(
			"refresh-token",
			"current-id-token",
		);

		expect(tokens.idToken).toBe("current-id-token");
	});

	it("rejects an initial response without an ID token", async () => {
		const gateway = createAuthHttpGateway({
			...config,
			fetcher: async () => tokenResponse(false),
		});

		await expect(
			gateway.exchangeAuthorizationCode("code", "verifier"),
		).rejects.toMatchObject({ code: "ID_TOKEN_MISSING" });
	});

	it("maps OAuth failures to stable auth errors", async () => {
		const fetcher: Fetcher = async () =>
			new Response(
				JSON.stringify({
					error: "invalid_grant",
					error_description: "Invalid refresh token",
				}),
				{ status: 400, headers: { "Content-Type": "application/json" } },
			);
		const gateway = createAuthHttpGateway({ ...config, fetcher });

		await expect(
			gateway.refreshAccessToken("stale-token", "id-token"),
		).rejects.toMatchObject({ code: "INVALID_GRANT", status: 400 });
	});
});
