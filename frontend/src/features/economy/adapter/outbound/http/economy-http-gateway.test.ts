import { describe, expect, it } from "bun:test";
import { createEconomyHttpGateway } from "./economy-http-gateway";

describe("HTTP economy gateway", () => {
	it("loads the authenticated wallet balance", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const gateway = createEconomyHttpGateway({
			baseUrl: "https://game.test",
			fetcher: async (input, init) => {
				requestedUrl = String(input);
				requestedInit = init;
				return Response.json({ balanceCoins: 125 });
			},
		});

		await expect(gateway.getWallet("access-token")).resolves.toEqual({
			balanceCoins: 125,
		});
		expect(requestedUrl).toBe("https://game.test/api/v1/economy/wallet");
		expect(requestedInit?.headers).toMatchObject({
			Authorization: "Bearer access-token",
		});
	});

	it("rejects a negative balance", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () => Response.json({ balanceCoins: -1 }),
		});
		await expect(gateway.getWallet("access-token")).rejects.toThrow();
	});
});
