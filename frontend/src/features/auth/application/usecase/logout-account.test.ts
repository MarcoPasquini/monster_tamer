import { describe, expect, it } from "bun:test";
import { MemoryTokenStore } from "@/features/auth/adapter/outbound/storage/memory-token-store";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
} from "@/features/auth/application/port/outbound/session-store";
import { AuthError } from "@/features/auth/domain/exception/auth-error";
import { createAuthSession } from "@/features/auth/domain/model/auth-session";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";
import { createLogoutAccountUseCase } from "./logout-account";

const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";
const transaction: AuthorizationTransaction = {
	state: "s".repeat(43),
	verifier: "v".repeat(64),
	challenge: "c".repeat(43),
	returnTo: "/",
	createdAt: Date.now(),
};

function setup(gateway: AuthGateway) {
	const tokens = new MemoryTokenStore();
	const encode = (value: object) => btoa(JSON.stringify(value));
	tokens.save(
		createAuthSession({
			accessToken: `${encode({ alg: "RS256" })}.${encode({ sub: accountId })}.signature`,
			refreshToken: "current-refresh-token",
			expiresIn: 900,
			scope: "game:read game:write",
		}),
	);
	let storedTransaction: AuthorizationTransaction | null = transaction;
	let localSessionActive = true;
	const transactions: AuthorizationTransactionStore = {
		get: () => storedTransaction,
		save: (value) => {
			storedTransaction = value;
		},
		clear: () => {
			storedTransaction = null;
		},
	};
	const localSession: LocalSessionIndicator = {
		has: () => localSessionActive,
		mark: () => {
			localSessionActive = true;
		},
		clear: () => {
			localSessionActive = false;
		},
	};
	const logout = createLogoutAccountUseCase({
		gateway,
		tokens,
		transactions,
		localSession,
	});
	return {
		logout,
		tokens,
		localSession,
		getTransaction: () => storedTransaction,
	};
}

function gatewayWithLogout(logout: AuthGateway["logout"]): AuthGateway {
	return {
		register: async () => ({ id: accountId, username: "field.user" }),
		login: async () => undefined,
		logout,
		exchangeAuthorizationCode: async () => {
			throw new Error("Not used");
		},
		refreshAccessToken: async () => {
			throw new Error("Not used");
		},
	};
}

describe("logout account", () => {
	it("revokes server credentials before clearing local state", async () => {
		let revokedRefreshToken: string | undefined;
		const context = setup(
			gatewayWithLogout(async (refreshToken) => {
				revokedRefreshToken = refreshToken;
			}),
		);

		await context.logout();

		expect(revokedRefreshToken).toBe("current-refresh-token");
		expect(context.tokens.get()).toBeNull();
		expect(context.getTransaction()).toBeNull();
		expect(context.localSession.has()).toBe(false);
	});

	it("keeps local state when server logout fails", async () => {
		const context = setup(
			gatewayWithLogout(async () => {
				throw new AuthError("NETWORK_ERROR", "IAM is unreachable");
			}),
		);

		await expect(context.logout()).rejects.toMatchObject({
			code: "NETWORK_ERROR",
		});
		expect(context.tokens.get()?.refreshToken).toBe("current-refresh-token");
		expect(context.getTransaction()).toEqual(transaction);
		expect(context.localSession.has()).toBe(true);
	});
});
