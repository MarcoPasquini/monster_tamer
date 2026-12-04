import { describe, expect, it } from "bun:test";
import { MemoryTokenStore } from "@/features/auth/adapter/outbound/storage/memory-token-store";
import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
} from "@/features/auth/application/port/outbound/session-store";
import { createCompleteAuthorizationUseCase } from "@/features/auth/application/usecase/complete-authorization";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";

const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";
const transaction: AuthorizationTransaction = {
	state: "s".repeat(43),
	verifier: "v".repeat(64),
	challenge: "c".repeat(43),
	returnTo: "/collection",
	createdAt: Date.now(),
};

function tokenSet() {
	const encode = (value: object) => btoa(JSON.stringify(value));
	return {
		accessToken: `${encode({ alg: "RS256" })}.${encode({ sub: accountId })}.signature`,
		refreshToken: "refresh-token",
		expiresIn: 900,
		scope: "game:read game:write",
	};
}

function setup() {
	let storedTransaction: AuthorizationTransaction | null = transaction;
	let marked = false;
	let exchanges = 0;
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
		has: () => marked,
		mark: () => {
			marked = true;
		},
		clear: () => {
			marked = false;
		},
	};
	const gateway: AuthGateway = {
		register: async () => ({ id: accountId, username: "field.user" }),
		login: async () => undefined,
		logout: async () => undefined,
		exchangeAuthorizationCode: async () => {
			exchanges += 1;
			return tokenSet();
		},
		refreshAccessToken: async () => tokenSet(),
	};
	const tokens = new MemoryTokenStore();
	const complete = createCompleteAuthorizationUseCase({
		gateway,
		transactions,
		tokens,
		localSession,
	});
	return {
		complete,
		tokens,
		getTransaction: () => storedTransaction,
		hasLocalSession: () => marked,
		getExchanges: () => exchanges,
	};
}

describe("complete authorization", () => {
	it("validates state, exchanges the code, and stores the session in memory", async () => {
		const context = setup();
		const result = await context.complete({
			code: "single-use-code",
			state: transaction.state,
		});

		expect(result.returnTo).toBe("/collection");
		expect(result.session.accountId).toBe(accountId);
		expect(context.tokens.get()?.accountId).toBe(accountId);
		expect(context.getTransaction()).toBeNull();
		expect(context.hasLocalSession()).toBe(true);
		expect(context.getExchanges()).toBe(1);
	});

	it("never exchanges a callback with mismatched state", async () => {
		const context = setup();
		await expect(
			context.complete({ code: "single-use-code", state: "invalid-state" }),
		).rejects.toEqual(
			expect.objectContaining({
				code: "INVALID_AUTHORIZATION_STATE",
			}),
		);
		expect(context.getExchanges()).toBe(0);
		expect(context.getTransaction()).toEqual(transaction);
	});

	it("does not exchange an OAuth error response", async () => {
		const context = setup();
		await expect(
			context.complete({
				error: "access_denied",
				error_description: "Access denied",
				state: transaction.state,
			}),
		).rejects.toEqual(expect.objectContaining({ code: "ACCESS_DENIED" }));
		expect(context.getExchanges()).toBe(0);
	});
});
