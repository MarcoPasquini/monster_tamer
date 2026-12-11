import { describe, expect, it } from "bun:test";
import { MemoryTokenStore } from "@/features/auth/adapter/outbound/storage/memory-token-store";
import type { AuthorizationRedirector } from "@/features/auth/application/port/outbound/authorization-ports";
import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
} from "@/features/auth/application/port/outbound/session-store";
import { createAuthSession } from "@/features/auth/domain/model/auth-session";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";
import { createLogoutAccountUseCase } from "./logout-account";

const accountId = "4f2ee126-012e-4ae3-a2ca-1d3c546c84f6";
const nonce = "n".repeat(43);
const transaction: AuthorizationTransaction = {
	state: "s".repeat(43),
	nonce,
	verifier: "v".repeat(64),
	challenge: "c".repeat(43),
	returnTo: "/",
	createdAt: Date.now(),
};

function jwt() {
	const encode = (value: object) => btoa(JSON.stringify(value));
	return `${encode({ alg: "RS256" })}.${encode({ sub: accountId, nonce })}.signature`;
}

describe("logout account", () => {
	it("clears local state and starts Keycloak RP-initiated logout", async () => {
		const tokens = new MemoryTokenStore();
		tokens.save(
			createAuthSession({
				accessToken: jwt(),
				idToken: jwt(),
				refreshToken: "current-refresh-token",
				expiresIn: 900,
				scope: "openid game:read game:write",
			}),
		);
		let storedTransaction: AuthorizationTransaction | null = transaction;
		let localSessionActive = true;
		let logoutIdToken: string | undefined;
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
		const redirector: AuthorizationRedirector = {
			redirect: () => undefined,
			logout: (idToken) => {
				logoutIdToken = idToken;
			},
		};
		const logout = createLogoutAccountUseCase({
			redirector,
			tokens,
			transactions,
			localSession,
		});

		await logout();

		expect(logoutIdToken).toBe(jwt());
		expect(tokens.get()).toBeNull();
		expect(storedTransaction).toBeNull();
		expect(localSession.has()).toBe(false);
	});
});
