import { describe, expect, it } from "bun:test";
import type { Species } from "@/features/catalog/domain/model/species";
import { listCatalogSpecies } from "./catalog-http-gateway";

const speciesResponse = {
	id: "51111111-1111-4111-8111-000000000003",
	code: "polve",
	name: "Polve",
	type: "FIRE",
	description:
		"Una volpe fulminea dallo sguardo vispo e dagli attacchi brucianti.",
	imageUrl: "https://cdn.monsters.test/species/polve.png",
	baseStats: { hp: 90, attack: 20, speed: 29 },
	abilities: [
		{
			id: "a1111111-1111-4111-8111-000000000001",
			code: "tornado-di-fuoco",
			name: "Tornado di fuoco",
			type: "FIRE",
			power: 20,
			accuracy: 100,
			description: "Scaglia un vortice rovente contro il bersaglio.",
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
								"https://localhost:8443/api/v1/catalog/assets/species/polve.png",
						},
					],
				}),
		});

		expect(species[0].imageUrl).toBe(
			"/api/v1/catalog/assets/species/polve.png",
		);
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
