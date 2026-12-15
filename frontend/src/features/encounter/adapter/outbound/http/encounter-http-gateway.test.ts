import { describe, expect, it } from "bun:test";
import { createEncounterHttpGateway } from "./encounter-http-gateway";

const ability = {
	id: "ability-1",
	code: "tornado-di-fuoco",
	name: "Tornado di fuoco",
	type: "FIRE",
	power: 20,
	accuracy: 100,
	description: "Scaglia un vortice rovente contro il bersaglio.",
};

const encounterResponse = {
	encounterId: "encounter-1",
	playerId: "player-1",
	optionGenerationId: "options-1",
	status: "ACTIVE",
	phase: "AWAITING_ACTION",
	version: 1,
	turnNumber: 1,
	threshold: 1,
	activeMonsterId: "monster-1",
	flightPenaltyMonsterId: null,
	teamMonsters: [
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
			currentHp: 70,
			maxHp: 80,
			attack: 30,
			speed: 25,
			alive: true,
			active: true,
			abilities: [ability],
		},
	],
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
		currentHp: 90,
		maxHp: 90,
		attack: 35,
		speed: 20,
		alive: true,
		abilities: [ability],
	},
	lastTurnSummary: null,
	immediateResult: null,
	startedAt: "2026-01-01T00:00:00Z",
	updatedAt: "2026-01-01T00:00:00Z",
	completedAt: null,
};

const optionsResponse = {
	optionGenerationId: "options-1",
	playerId: "player-1",
	teamVersion: 3,
	teamHarmonicLevel: 4,
	options: [
		{
			...encounterResponse.opponent,
			currentHp: undefined,
			alive: undefined,
		},
	],
	createdAt: "2026-01-01T00:00:00Z",
	updatedAt: "2026-01-01T00:00:00Z",
};

describe("HTTP encounter gateway", () => {
	it("generates one locked preview with an idempotency key", async () => {
		let requestedInit: RequestInit | undefined;
		const gateway = createEncounterHttpGateway({
			proxyCatalogAssets: true,
			fetcher: async (_input, init) => {
				requestedInit = init;
				return Response.json(optionsResponse);
			},
		});

		const result = await gateway.generateOptions({
			accessToken: "access-token",
			command: { idempotencyKey: "preview-key" },
		});
		expect(requestedInit?.method).toBe("POST");
		expect(new Headers(requestedInit?.headers).get("Idempotency-Key")).toBe(
			"preview-key",
		);
		expect(result.options).toHaveLength(1);
		expect(result.options[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/margosta.png",
		);
	});

	it("loads and maps an active encounter", async () => {
		const gateway = createEncounterHttpGateway({
			proxyCatalogAssets: true,
			fetcher: async () =>
				Response.json({ active: true, encounter: encounterResponse }),
		});
		const result = await gateway.getActiveEncounter({
			accessToken: "access-token",
		});
		expect(result.encounter?.teamMonsters[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/polve.png",
		);
	});

	it("supports an empty active-encounter response", async () => {
		const gateway = createEncounterHttpGateway({
			fetcher: async () => Response.json({ active: false }),
		});
		expect(
			await gateway.getActiveEncounter({ accessToken: "access-token" }),
		).toEqual({ active: false, encounter: null });
	});

	it("starts the displayed preview and retains its start identity", async () => {
		let requestedInit: RequestInit | undefined;
		const gateway = createEncounterHttpGateway({
			proxyCatalogAssets: false,
			fetcher: async (_input, init) => {
				requestedInit = init;
				return Response.json(encounterResponse);
			},
		});
		await gateway.startEncounter({
			accessToken: "access-token",
			command: {
				idempotencyKey: "start-key",
				optionGenerationId: "options-1",
				selectedSpeciesId: "species-2",
			},
		});
		expect(new Headers(requestedInit?.headers).get("Idempotency-Key")).toBe(
			"start-key",
		);
		expect(requestedInit?.body).toBe(
			'{"optionGenerationId":"options-1","selectedSpeciesId":"species-2"}',
		);
	});

	it("sends the exact attack command and version", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const gateway = createEncounterHttpGateway({
			proxyCatalogAssets: false,
			fetcher: async (input, init) => {
				requestedUrl = String(input);
				requestedInit = init;
				return Response.json({
					commandId: "command-1",
					sequenceNumber: 1,
					actionAppliedAt: "2026-01-01T00:00:01Z",
					turnSummary: {
						sequenceNumber: 1,
						turnNumber: 1,
						actionType: "ATTACK",
						events: [],
						resultingStatus: "ACTIVE",
						resultingPhase: "AWAITING_ACTION",
					},
					encounter: encounterResponse,
				});
			},
		});
		await gateway.executeAction({
			accessToken: "access-token",
			command: {
				encounterId: "encounter 1",
				commandId: "command-1",
				expectedVersion: 4,
				type: "ATTACK",
				abilityId: "ability-1",
			},
		});
		expect(requestedUrl).toBe("/api/v1/encounters/encounter%201/actions");
		expect(new Headers(requestedInit?.headers).get("Idempotency-Key")).toBe(
			"command-1",
		);
		expect(requestedInit?.body).toBe(
			'{"commandId":"command-1","expectedVersion":4,"type":"ATTACK","abilityId":"ability-1"}',
		);
	});

	it("loads the persisted action log by encoded encounter ID", async () => {
		let requestedUrl = "";
		const gateway = createEncounterHttpGateway({
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json({ encounterId: "encounter 1", actions: [] });
			},
		});
		await gateway.listActions("access-token", "encounter 1");
		expect(requestedUrl).toBe("/api/v1/encounters/encounter%201/actions");
	});

	it("accepts nullable Jackson fields omitted from the JSON", async () => {
		const response: Record<string, unknown> = { ...encounterResponse };
		delete response.flightPenaltyMonsterId;
		delete response.lastTurnSummary;
		delete response.immediateResult;
		delete response.completedAt;
		const gateway = createEncounterHttpGateway({
			fetcher: async () => Response.json(response),
		});
		const result = await gateway.getEncounter("access-token", "encounter-1");
		expect(result.flightPenaltyMonsterId).toBeNull();
		expect(result.lastTurnSummary).toBeNull();
		expect(result.immediateResult).toBeNull();
		expect(result.completedAt).toBeNull();
	});

	it("rejects unknown encounter states", async () => {
		const gateway = createEncounterHttpGateway({
			fetcher: async () =>
				Response.json({ ...encounterResponse, status: "UNKNOWN" }),
		});
		await expect(
			gateway.getEncounter("access-token", "encounter-1"),
		).rejects.toThrow();
	});
});
