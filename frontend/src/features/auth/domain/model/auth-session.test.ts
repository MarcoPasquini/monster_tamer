import { describe, expect, it } from "bun:test";
import { createAuthSession } from "./auth-session";

function accessToken(subject: string) {
	const encode = (value: object) =>
		btoa(JSON.stringify(value))
			.replace(/\+/g, "-")
			.replace(/\//g, "_")
			.replace(/=+$/g, "");
	return `${encode({ alg: "RS256", typ: "at+jwt" })}.${encode({ sub: subject })}.signature`;
}

describe("auth session", () => {
	it("maps a token response to an in-memory session", () => {
		const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";
		const session = createAuthSession(
			{
				accessToken: accessToken(accountId),
				refreshToken: "refresh-token",
				expiresIn: 900,
				scope: "game:read game:write",
			},
			1_000_000,
		);

		expect(session.accountId).toBe(accountId);
		expect(session.expiresAt).toBe(1_900_000);
		expect(session.scopes).toEqual(["game:read", "game:write"]);
	});

	it("rejects a token without a valid subject", () => {
		expect(() =>
			createAuthSession({
				accessToken: accessToken("not-a-uuid"),
				refreshToken: "refresh-token",
				expiresIn: 900,
				scope: "game:read",
			}),
		).toThrow();
	});
});
