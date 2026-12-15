import { describe, expect, it } from "bun:test";
import { createCollectionHttpGateway } from "./collection-http-gateway";

const ownedMonsterResponse = {
	id: "monster-1",
	speciesId: "species-1",
	speciesCode: "pyrokit",
	speciesName: "Pyrokit",
	elementType: "FIRE",
	imageUrl: "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
	level: 1,
	currentHp: 95,
	maxHp: 95,
	attack: 26,
	speed: 24,
	status: "AVAILABLE",
	inTeam: true,
	teamSlotPosition: 1,
	abilities: [],
};

describe("HTTP collection gateway", () => {
	it("loads the roster and proxies catalog images in development", async () => {
		let requestedUrl = "";
		const gateway = createCollectionHttpGateway({
			baseUrl: "https://game.test",
			proxyCatalogAssets: true,
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json({
					monsters: [ownedMonsterResponse],
					totalCount: 1,
					availableCount: 1,
					knockedDownCount: 0,
				});
			},
		});

		const roster = await gateway.listRoster("access-token");
		expect(requestedUrl).toBe("https://game.test/api/v1/roster/monsters");
		expect(roster.totalCount).toBe(1);
		expect(roster.monsters[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/pyrokit.svg",
		);
	});

	it("loads one owned monster through its ownership-protected route", async () => {
		let requestedUrl = "";
		const gateway = createCollectionHttpGateway({
			proxyCatalogAssets: false,
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json(ownedMonsterResponse);
			},
		});

		const monster = await gateway.getOwnedMonster("access-token", "monster 1");
		expect(requestedUrl).toBe("/api/v1/roster/monsters/monster%201");
		expect(monster.speciesName).toBe("Pyrokit");
		expect(monster.currentHp).toBe(95);
	});

	it("loads the current team with slot validity", async () => {
		let requestedUrl = "";
		const gateway = createCollectionHttpGateway({
			proxyCatalogAssets: false,
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json({
					version: 1,
					valid: true,
					validationErrors: [],
					slots: [{ slotPosition: 1, monster: ownedMonsterResponse }],
				});
			},
		});

		const team = await gateway.getCurrentTeam("access-token");
		expect(requestedUrl).toBe("/api/v1/teams/current");
		expect(team.valid).toBe(true);
		expect(team.slots[0].monster.speciesName).toBe("Pyrokit");
	});

	it("saves the ordered draft against the loaded team version", async () => {
		let requestedInit: RequestInit | undefined;
		const gateway = createCollectionHttpGateway({
			proxyCatalogAssets: false,
			fetcher: async (_input, init) => {
				requestedInit = init;
				return Response.json({
					version: 5,
					valid: true,
					validationErrors: [],
					slots: [{ slotPosition: 1, monster: ownedMonsterResponse }],
				});
			},
		});

		const result = await gateway.saveCurrentTeam({
			accessToken: "access-token",
			monsterIds: ["monster-1"],
			expectedVersion: 4,
		});
		expect(requestedInit?.method).toBe("PUT");
		expect(requestedInit?.body).toBe(
			'{"monsterIds":["monster-1"],"expectedVersion":4}',
		);
		expect(result.version).toBe(5);
	});

	it("rejects unknown monster status values", async () => {
		const gateway = createCollectionHttpGateway({
			fetcher: async () =>
				Response.json({
					monsters: [{ ...ownedMonsterResponse, status: "UNKNOWN" }],
					totalCount: 1,
					availableCount: 1,
					knockedDownCount: 0,
				}),
		});

		await expect(gateway.listRoster("access-token")).rejects.toThrow();
	});
});
