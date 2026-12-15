import { describe, expect, it } from "bun:test";
import { createHistoryHttpGateway } from "./history-http-gateway";

const historyResponse = {
	historyId: "history-1",
	encounterId: "encounter 1",
	settlementId: "settlement-1",
	playerId: "player-1",
	outcome: "VICTORY",
	completedAt: "2026-01-01T00:00:00Z",
	settledAt: "2026-01-01T00:00:02Z",
	recordedAt: "2026-01-01T00:00:03Z",
	totalTurns: 3,
	threshold: 1,
	opponent: {
		speciesId: "species-2",
		speciesCode: "margosta",
		speciesName: "Margosta",
		elementType: "WATER",
		description: "A wild opponent.",
		imageUrl:
			"https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
		level: 5,
		threshold: 1,
		maxHp: 90,
		attack: 35,
		speed: 20,
		abilities: [],
	},
	team: [
		{
			slotPosition: 1,
			ownedMonsterId: "monster-1",
			speciesId: "species-1",
			speciesCode: "polve",
			speciesName: "Polve",
			elementType: "FIRE",
			imageUrl:
				"https://localhost:8443/api/v1/catalog/assets/species/polve.png",
			level: 4,
			initialHp: 80,
			remainingHp: 40,
			maxHp: 80,
			attack: 30,
			speed: 25,
			abilities: [],
		},
	],
	rewards: {
		totalCoins: 113,
		baseCoins: 113,
		duplicateBonusCoins: 0,
		walletTransactionId: "transaction-1",
	},
	consequences: {
		acquisitionOutcome: "ACQUIRED",
		acquiredMonster: {
			ownedMonsterId: "monster-2",
			speciesId: "species-2",
			speciesCode: "margosta",
			speciesName: "Margosta",
			elementType: "WATER",
			imageUrl:
				"https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
			level: 5,
			currentHp: 23,
			maxHp: 90,
			attack: 35,
			speed: 20,
			status: "AVAILABLE",
		},
		upgradedMonster: null,
		duplicateSpeciesId: null,
		lostMonsters: [],
		knockedDownMonsters: [],
	},
};

describe("HTTP history gateway", () => {
	it("loads settled details and maps every catalog asset", async () => {
		let requestedUrl = "";
		const gateway = createHistoryHttpGateway({
			proxyCatalogAssets: true,
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json(historyResponse);
			},
		});

		const result = await gateway.getEncounterDetail(
			"access-token",
			"encounter 1",
		);
		expect(requestedUrl).toBe("/api/v1/history/encounters/encounter%201");
		expect(result.opponent.imageUrl).toBe(
			"/api/v1/catalog/assets/species/margosta.png",
		);
		expect(result.team[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/polve.png",
		);
		expect(result.consequences.acquiredMonster?.imageUrl).toBe(
			"/api/v1/catalog/assets/species/margosta.png",
		);
		expect(result.consequences.acquiredMonster?.previousLevel).toBeNull();
	});

	it("loads filtered pages and maps list snapshot assets", async () => {
		let requestedUrl = "";
		const gateway = createHistoryHttpGateway({
			proxyCatalogAssets: true,
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json({
					entries: [
						{
							...historyResponse,
							opponent: {
								speciesId: "species-2",
								speciesCode: "margosta",
								speciesName: "Margosta",
								elementType: "WATER",
								imageUrl:
									"https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
								level: 5,
								threshold: 1,
							},
							team: historyResponse.team.map(
								({ attack, speed, abilities, ...member }) => member,
							),
							consequences: {
								...historyResponse.consequences,
								acquiredMonster: {
									ownedMonsterId: "monster-2",
									speciesId: "species-2",
									speciesCode: "margosta",
									speciesName: "Margosta",
									elementType: "WATER",
									imageUrl:
										"https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
									level: 5,
								},
							},
						},
					],
					totalCount: 13,
					limit: 12,
					offset: 12,
					hasMore: false,
				});
			},
		});

		const result = await gateway.getEncounterList("access-token", {
			outcome: "VICTORY",
			limit: 12,
			offset: 12,
		});
		expect(requestedUrl).toBe(
			"/api/v1/history/encounters?limit=12&offset=12&outcome=VICTORY",
		);
		expect(result.entries[0].opponent.imageUrl).toBe(
			"/api/v1/catalog/assets/species/margosta.png",
		);
		expect(
			result.entries[0].consequences.acquiredMonster?.previousLevel,
		).toBeNull();
	});

	it("rejects malformed settled outcomes", async () => {
		const gateway = createHistoryHttpGateway({
			fetcher: async () =>
				Response.json({ ...historyResponse, outcome: "ACTIVE" }),
		});
		await expect(
			gateway.getEncounterDetail("access-token", "encounter-1"),
		).rejects.toThrow();
	});
});
