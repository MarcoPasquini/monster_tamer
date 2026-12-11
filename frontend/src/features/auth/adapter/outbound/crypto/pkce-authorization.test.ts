import { describe, expect, it } from "bun:test";
import { PkceAuthorizationTransactionGenerator } from "./pkce-authorization";

describe("PKCE authorization transactions", () => {
	it("creates unique S256 transactions", async () => {
		const generator = new PkceAuthorizationTransactionGenerator();
		const first = await generator.create("/collection");
		const second = await generator.create("/collection");

		expect(first.state).toHaveLength(43);
		expect(first.nonce).toHaveLength(43);
		expect(first.nonce).not.toBe(first.state);
		expect(first.verifier).toHaveLength(86);
		expect(first.challenge).toMatch(/^[A-Za-z0-9_-]{43}$/);
		expect(first.challenge).not.toBe(first.verifier);
		expect(first.state).not.toBe(second.state);
		expect(first.verifier).not.toBe(second.verifier);
		expect(first.returnTo).toBe("/collection");
	});

	it("rejects external return locations", async () => {
		const generator = new PkceAuthorizationTransactionGenerator();
		await expect(generator.create("https://example.com")).rejects.toThrow();
		await expect(generator.create("//example.com")).rejects.toThrow();
	});
});
