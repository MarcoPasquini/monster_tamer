import { describe, expect, it } from "bun:test";
import { MemoryTokenStore } from "@/features/auth/adapter/outbound/storage/memory-token-store";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type { LocalSessionIndicator } from "@/features/auth/application/port/outbound/session-store";
import { AuthError } from "@/features/auth/domain/exception/auth-error";
import { createAuthSession } from "@/features/auth/domain/model/auth-session";
import { createRefreshAccessTokenUseCase } from "./refresh-access-token";

const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";

function tokenSet(refreshToken: string) {
	const encode = (value: object) => btoa(JSON.stringify(value));
	return {
		accessToken: `${encode({ alg: "RS256" })}.${encode({ sub: accountId })}.signature`,
		refreshToken,
		expiresIn: 900,
		scope: "game:read game:write",
	};
}

function setup(gateway: AuthGateway) {
	const tokens = new MemoryTokenStore();
	tokens.save(createAuthSession(tokenSet("current-refresh-token")));
	let localSessionActive = true;
	const localSession: LocalSessionIndicator = {
		has: () => localSessionActive,
		mark: () => {
			localSessionActive = true;
		},
		clear: () => {
			localSessionActive = false;
		},
	};
	const refresh = createRefreshAccessTokenUseCase({
		gateway,
		tokens,
		localSession,
	});
	return { tokens, localSession, refresh };
}

function unusedGateway(overrides: Partial<AuthGateway>): AuthGateway {
	return {
		register: async () => ({ id: accountId, username: "field.user" }),
		login: async () => undefined,
		logout: async () => undefined,
		exchangeAuthorizationCode: async () => tokenSet("unused"),
		refreshAccessToken: async () => tokenSet("rotated-refresh-token"),
		...overrides,
	};
}

describe("refresh access token", () => {
	it("coordinates concurrent calls and stores the rotated token", async () => {
		let requests = 0;
		let resolveRequest:
			| ((value: ReturnType<typeof tokenSet>) => void)
			| undefined;
		const gateway = unusedGateway({
			refreshAccessToken: () => {
				requests += 1;
				return new Promise((resolve) => {
					resolveRequest = resolve;
				});
			},
		});
		const context = setup(gateway);

		const first = context.refresh();
		const second = context.refresh();
		resolveRequest?.(tokenSet("rotated-refresh-token"));
		const [firstSession, secondSession] = await Promise.all([first, second]);

		expect(requests).toBe(1);
		expect(firstSession.refreshToken).toBe("rotated-refresh-token");
		expect(secondSession.refreshToken).toBe("rotated-refresh-token");
		expect(context.tokens.get()?.refreshToken).toBe("rotated-refresh-token");
	});

	it("clears local state when IAM rejects the refresh token", async () => {
		const gateway = unusedGateway({
			refreshAccessToken: async () => {
				throw new AuthError("INVALID_GRANT", "Invalid refresh token", 400);
			},
		});
		const context = setup(gateway);

		await expect(context.refresh()).rejects.toMatchObject({
			code: "INVALID_GRANT",
		});
		expect(context.tokens.get()).toBeNull();
		expect(context.localSession.has()).toBe(false);
	});
});
