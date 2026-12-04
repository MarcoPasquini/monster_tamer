import { describe, expect, it } from "bun:test";
import { createAuthHttpGateway } from "./auth-http-gateway";
import type { Fetcher } from "./http-client";

const config = {
	baseUrl: "https://iam.test",
	clientId: "monster-tamer-web",
	redirectUri: "http://localhost:3000/auth/callback",
	scope: "game:read game:write",
};

describe("HTTP auth gateway", () => {
	it("registers normalized credentials with cookies and no caching", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const fetcher: Fetcher = async (input, init) => {
			requestedUrl = String(input);
			requestedInit = init;
			return new Response(
				JSON.stringify({
					id: "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6",
					username: "field.user",
				}),
				{ status: 201, headers: { "Content-Type": "application/json" } },
			);
		};
		const gateway = createAuthHttpGateway({ ...config, fetcher });
		const account = await gateway.register({
			username: "field.user",
			password: "a-secure-password",
		});

		expect(account.username).toBe("field.user");
		expect(requestedUrl).toBe("https://iam.test/api/v1/auth/register");
		expect(requestedInit?.credentials).toBe("include");
		expect(requestedInit?.cache).toBe("no-store");
		expect(JSON.parse(String(requestedInit?.body))).toEqual({
			username: "field.user",
			password: "a-secure-password",
		});
	});

	it("maps an authorization-code exchange to a domain token set", async () => {
		let body = "";
		const fetcher: Fetcher = async (_input, init) => {
			body = String(init?.body);
			return new Response(
				JSON.stringify({
					access_token: "access-token",
					token_type: "Bearer",
					expires_in: 900,
					refresh_token: "refresh-token",
					scope: "game:read game:write",
				}),
				{ status: 200, headers: { "Content-Type": "application/json" } },
			);
		};
		const gateway = createAuthHttpGateway({ ...config, fetcher });
		const tokens = await gateway.exchangeAuthorizationCode("code", "verifier");

		expect(tokens).toEqual({
			accessToken: "access-token",
			refreshToken: "refresh-token",
			expiresIn: 900,
			scope: "game:read game:write",
		});
		const parameters = new URLSearchParams(body);
		expect(parameters.get("grant_type")).toBe("authorization_code");
		expect(parameters.get("code_verifier")).toBe("verifier");
		expect(parameters.get("redirect_uri")).toBe(config.redirectUri);
	});

	it("sends the refresh token to the idempotent logout endpoint", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const fetcher: Fetcher = async (input, init) => {
			requestedUrl = String(input);
			requestedInit = init;
			return new Response(null, { status: 204 });
		};
		const gateway = createAuthHttpGateway({ ...config, fetcher });

		await gateway.logout("refresh-token");

		expect(requestedUrl).toBe("https://iam.test/api/v1/auth/logout");
		expect(requestedInit?.method).toBe("POST");
		expect(requestedInit?.credentials).toBe("include");
		expect(JSON.parse(String(requestedInit?.body))).toEqual({
			refresh_token: "refresh-token",
		});
	});

	it("maps RFC 9457 failures to stable auth errors", async () => {
		const fetcher: Fetcher = async () =>
			new Response(
				JSON.stringify({
					code: "INVALID_CREDENTIALS",
					detail: "Invalid username or password",
				}),
				{
					status: 401,
					headers: { "Content-Type": "application/problem+json" },
				},
			);
		const gateway = createAuthHttpGateway({ ...config, fetcher });

		await expect(
			gateway.login({ username: "field.user", password: "incorrect" }),
		).rejects.toMatchObject({
			code: "INVALID_CREDENTIALS",
			status: 401,
		});
	});
});
