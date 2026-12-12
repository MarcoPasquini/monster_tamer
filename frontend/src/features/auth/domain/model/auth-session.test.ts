import { describe, expect, it } from "bun:test";
import { createAuthSession } from "./auth-session";

const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";
const nonce = "n".repeat(43);

function encode(value: object) {
	return btoa(JSON.stringify(value))
		.replace(/\+/g, "-")
		.replace(/\//g, "_")
		.replace(/=+$/g, "");
}

function token(subject: string, tokenNonce: string | undefined = nonce) {
	return `${encode({ alg: "RS256" })}.${encode({ sub: subject, nonce: tokenNonce })}.signature`;
}

function tokens() {
	return {
		accessToken: token(accountId),
		idToken: token(accountId),
		refreshToken: "refresh-token",
		expiresIn: 900,
		scope: "openid game:read game:write",
	};
}

describe("auth session", () => {
	it("maps a token response to an in-memory session", () => {
		const session = createAuthSession(tokens(), 1_000_000, nonce);

		expect(session.accountId).toBe(accountId);
		expect(session.expiresAt).toBe(1_900_000);
		expect(session.scopes).toEqual(["openid", "game:read", "game:write"]);
	});

	it("accepts a refreshed ID token without a nonce", () => {
		const session = createAuthSession({
			...tokens(),
			idToken: token(accountId, undefined),
		});

		expect(session.accountId).toBe(accountId);
	});

	it("rejects a token without a valid subject", () => {
		expect(() =>
			createAuthSession({ ...tokens(), accessToken: token("not-a-uuid") }),
		).toThrow();
	});

	it("rejects an ID token from another authorization transaction", () => {
		expect(() =>
			createAuthSession(tokens(), 1_000_000, "different-nonce"),
		).toThrow();
	});

	it("rejects mismatched identity and access token subjects", () => {
		expect(() =>
			createAuthSession({
				...tokens(),
				idToken: token("11111111-1111-4111-8111-111111111111"),
			}),
		).toThrow();
	});
});
