import { describe, expect, it } from "bun:test";
import { createEconomyHttpGateway } from "./economy-http-gateway";

const dailyBonusResponse = {
	gameDate: "2026-12-15",
	walletBalanceCoins: 0,
	claimedToday: false,
	streakDaysIfClaimedToday: 1,
	todayRewardCoins: 100,
	nextGameDate: "2026-12-16",
	nextDayRewardCoins: 125,
	claimedDatesThisMonth: [],
};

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

	it("loads the UTC daily-bonus calendar", async () => {
		let requestedUrl = "";
		const gateway = createEconomyHttpGateway({
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json(dailyBonusResponse);
			},
		});
		await expect(gateway.getDailyBonusStatus("access-token")).resolves.toEqual(
			dailyBonusResponse,
		);
		expect(requestedUrl).toBe("/api/v1/economy/daily-bonus");
	});

	it("retries a daily claim with the original idempotency key", async () => {
		const requests: RequestInit[] = [];
		const gateway = createEconomyHttpGateway({
			fetcher: async (_input, init) => {
				requests.push(init ?? {});
				return Response.json({
					gameDate: "2026-12-15",
					streakDays: 1,
					coinsGranted: 100,
					walletBalanceCoins: 100,
					nextGameDate: "2026-12-16",
					nextDayRewardCoins: 125,
				});
			},
		});
		const claim = { idempotencyKey: "daily-claim-1" };
		await gateway.claimDailyBonus({ accessToken: "access-token", claim });
		await gateway.claimDailyBonus({ accessToken: "access-token", claim });

		expect(requests).toHaveLength(2);
		for (const request of requests) {
			expect(request.method).toBe("POST");
			expect(request.headers).toMatchObject({
				"Idempotency-Key": "daily-claim-1",
			});
		}
	});

	it("rejects a negative balance", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () => Response.json({ balanceCoins: -1 }),
		});
		await expect(gateway.getWallet("access-token")).rejects.toThrow();
	});
});
