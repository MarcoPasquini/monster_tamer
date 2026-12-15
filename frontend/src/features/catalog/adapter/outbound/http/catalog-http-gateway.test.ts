import { describe, expect, it } from "bun:test";
import type { Species } from "@/features/catalog/domain/model/species";
import { getSpeciesAsciiArt, listCatalogSpecies } from "./catalog-http-gateway";

const speciesResponse = {
	id: "51111111-1111-4111-8111-000000000001",
	code: "pyrokit",
	name: "Pyrokit",
	type: "FIRE",
	description: "An agile ember fox.",
	imageUrl: "https://cdn.monsters.test/species/pyrokit.svg",
	asciiArtUrl: "https://cdn.monsters.test/species/pyrokit.ascii.v1.json",
	baseStats: { hp: 95, attack: 26, speed: 24 },
	abilities: [
		{
			id: "a1111111-1111-4111-8111-000000000001",
			code: "ember-claw",
			name: "Ember Claw",
			type: "FIRE",
			power: 45,
			accuracy: 100,
			description: "Slashes the target with blazing claws.",
		},
	],
} satisfies Species;

describe("HTTP catalog gateway", () => {
	it("loads and validates species with the current bearer token", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const species = await listCatalogSpecies({
			accessToken: "field-access-token",
			baseUrl: "https://game.test/",
			proxyCatalogAssets: false,
			fetcher: async (input, init) => {
				requestedUrl = String(input);
				requestedInit = init;
				return Response.json({ species: [speciesResponse] });
			},
		});

		expect(requestedUrl).toBe("https://game.test/api/v1/catalog/species");
		expect(requestedInit?.cache).toBe("no-store");
		expect(requestedInit?.headers).toMatchObject({
			Accept: "application/json",
			Authorization: "Bearer field-access-token",
		});
		expect(species).toEqual([speciesResponse]);
	});

	it("routes catalog assets through the same-origin development proxy", async () => {
		const species = await listCatalogSpecies({
			accessToken: "field-access-token",
			proxyCatalogAssets: true,
			fetcher: async () =>
				Response.json({
					species: [
						{
							...speciesResponse,
							imageUrl:
								"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
							asciiArtUrl:
								"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.ascii.v1.json",
						},
					],
				}),
		});

		expect(species[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/pyrokit.svg",
		);
		expect(species[0].asciiArtUrl).toBe(
			"/api/v1/catalog/assets/species/pyrokit.ascii.v1.json",
		);
	});

	it("loads public versioned ASCII art with immutable caching", async () => {
		const asciiArt = {
			schemaVersion: 1 as const,
			views: {
				front: ["( o o )"],
				back: ["(_____)"],
			},
			animations: {
				idle: {
					frameDurationMs: 650,
					frames: [
						{ front: ["( o o )"], back: ["(_____)"] },
						{ front: ["( - o )"], back: ["(_____)"] },
					],
				},
			},
		};
		let requestedInit: RequestInit | undefined;
		const result = await getSpeciesAsciiArt({
			asciiArtUrl: speciesResponse.asciiArtUrl,
			fetcher: async (_input, init) => {
				requestedInit = init;
				return Response.json(asciiArt);
			},
		});

		expect(requestedInit).toEqual({
			cache: "force-cache",
			headers: { Accept: "application/json" },
		});
		expect(result).toEqual(asciiArt);
	});

	it("rejects malformed ASCII art manifests", async () => {
		await expect(
			getSpeciesAsciiArt({
				asciiArtUrl: speciesResponse.asciiArtUrl,
				fetcher: async () => Response.json({ schemaVersion: 2 }),
			}),
		).rejects.toThrow();
	});

	it("rejects unsuccessful catalog responses", async () => {
		await expect(
			listCatalogSpecies({
				accessToken: "expired-token",
				baseUrl: "https://game.test",
				fetcher: async () => new Response(null, { status: 401 }),
			}),
		).rejects.toMatchObject({
			status: 401,
			code: "REQUEST_FAILED",
		});
	});
});
