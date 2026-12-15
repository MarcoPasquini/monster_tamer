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

	it("loads configured potion options", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () =>
				Response.json([{ tier: "BASE", priceCoins: 100, healAmountHp: 25 }]),
		});
		await expect(gateway.getPotionOptions("access-token")).resolves.toEqual([
			{ tier: "BASE", priceCoins: 100, healAmountHp: 25 },
		]);
	});

	it("retries healing with the same key, monster and potion", async () => {
		const requests: RequestInit[] = [];
		const gateway = createEconomyHttpGateway({
			fetcher: async (_input, init) => {
				requests.push(init ?? {});
				return Response.json({
					operationId: "operation-1",
					ownedMonsterId: "monster-1",
					potionTier: "PRO",
					coinsSpent: 200,
					healedAmountHp: 50,
					currentHp: 50,
					maxHp: 100,
					walletBalanceCoins: 300,
				});
			},
		});
		const purchase = {
			idempotencyKey: "heal-1",
			ownedMonsterId: "monster-1",
			potionTier: "PRO" as const,
		};
		await gateway.healOwnedMonster({ accessToken: "access-token", purchase });
		await gateway.healOwnedMonster({ accessToken: "access-token", purchase });

		expect(requests).toHaveLength(2);
		for (const request of requests) {
			expect(request.headers).toMatchObject({ "Idempotency-Key": "heal-1" });
			expect(request.body).toBe(
				'{"ownedMonsterId":"monster-1","potionTier":"PRO"}',
			);
		}
	});

	it("loads the current level-up quote", async () => {
		let requestedUrl = "";
		const quote = {
			ownedMonsterId: "monster-1",
			currentLevel: 4,
			priceCoins: 650,
			successfulUpgradeCount: 1,
			pricingRuleVersion: "level-up-v1",
		};
		const gateway = createEconomyHttpGateway({
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json(quote);
			},
		});

		await expect(
			gateway.getUpgradeQuote("access-token", "monster-1"),
		).resolves.toEqual(quote);
		expect(requestedUrl).toBe(
			"/api/v1/economy/upgrades/quote?ownedMonsterId=monster-1",
		);
	});

	it("retries an upgrade with the same key and quoted count", async () => {
		const requests: RequestInit[] = [];
		const gateway = createEconomyHttpGateway({
			fetcher: async (_input, init) => {
				requests.push(init ?? {});
				return Response.json({
					operationId: "operation-1",
					ownedMonsterId: "monster-1",
					coinsSpent: 650,
					newLevel: 5,
					successfulUpgradeCount: 2,
					walletBalanceCoins: 350,
				});
			},
		});
		const purchase = {
			idempotencyKey: "upgrade-1",
			ownedMonsterId: "monster-1",
			expectedSuccessfulUpgradeCount: 1,
		};
		await gateway.upgradeOwnedMonster({
			accessToken: "access-token",
			purchase,
		});
		await gateway.upgradeOwnedMonster({
			accessToken: "access-token",
			purchase,
		});

		expect(requests).toHaveLength(2);
		for (const request of requests) {
			expect(request.method).toBe("POST");
			expect(request.headers).toMatchObject({
				"Idempotency-Key": "upgrade-1",
			});
			expect(request.body).toBe(
				'{"ownedMonsterId":"monster-1","expectedSuccessfulUpgradeCount":1}',
			);
		}
	});

	it("rejects an invalid upgrade quote", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () =>
				Response.json({
					ownedMonsterId: "monster-1",
					currentLevel: 4,
					priceCoins: 650,
					successfulUpgradeCount: -1,
					pricingRuleVersion: "level-up-v1",
				}),
		});
		await expect(
			gateway.getUpgradeQuote("access-token", "monster-1"),
		).rejects.toThrow();
	});

	it("rejects a negative balance", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () => Response.json({ balanceCoins: -1 }),
		});
		await expect(gateway.getWallet("access-token")).rejects.toThrow();
	});

	it("loads encounter settlement status across PENDING, COMPLETED, and FAILED", async () => {
		const pendingGateway = createEconomyHttpGateway({
			fetcher: async (input) => {
				expect(String(input)).toBe("/api/v1/economy/settlements/enc-1");
				return Response.json({
					encounterId: "enc-1",
					settlementId: "set-1",
					status: "PENDING",
					outcome: "VICTORY",
					completedAt: "2026-12-15T20:00:00Z",
					settledAt: null,
					rewards: null,
					consequences: null,
				});
			},
		});
		await expect(
			pendingGateway.getEncounterSettlementStatus("access-token", "enc-1"),
		).resolves.toMatchObject({ status: "PENDING", settledAt: null });

		const completedGateway = createEconomyHttpGateway({
			fetcher: async () =>
				Response.json({
					encounterId: "enc-1",
					settlementId: "set-1",
					status: "COMPLETED",
					outcome: "VICTORY",
					completedAt: "2026-12-15T20:00:00Z",
					settledAt: "2026-12-15T20:00:01Z",
					rewards: {
						baseCoins: 100,
						duplicateBonusCoins: 0,
						totalCoins: 100,
						walletTransactionId: "tx-1",
					},
					consequences: {
						acquisitionOutcome: "ACQUIRED",
						acquiredMonster: { ownedMonsterId: "mon-2" },
						upgradedMonster: null,
						duplicateSpeciesId: null,
						lostMonsterIds: [],
						knockedDownMonsters: [],
					},
				}),
		});
		await expect(
			completedGateway.getEncounterSettlementStatus("access-token", "enc-1"),
		).resolves.toMatchObject({
			status: "COMPLETED",
			consequences: {
				acquisitionOutcome: "ACQUIRED",
				acquiredMonster: { ownedMonsterId: "mon-2" },
			},
		});

		const failedGateway = createEconomyHttpGateway({
			fetcher: async () =>
				Response.json({
					encounterId: "enc-1",
					settlementId: "set-1",
					status: "FAILED",
					outcome: "DEFEAT",
					completedAt: "2026-12-15T20:00:00Z",
					settledAt: null,
					rewards: null,
					consequences: null,
				}),
		});
		await expect(
			failedGateway.getEncounterSettlementStatus("access-token", "enc-1"),
		).resolves.toMatchObject({ status: "FAILED" });
	});

	it("rejects malformed encounter settlement status", async () => {
		const gateway = createEconomyHttpGateway({
			fetcher: async () =>
				Response.json({
					encounterId: "enc-1",
					settlementId: "set-1",
					status: "UNKNOWN",
					outcome: "VICTORY",
					completedAt: "2026-12-15T20:00:00Z",
					settledAt: null,
					rewards: null,
					consequences: null,
				}),
		});
		await expect(
			gateway.getEncounterSettlementStatus("access-token", "enc-1"),
		).rejects.toThrow();
	});
});
