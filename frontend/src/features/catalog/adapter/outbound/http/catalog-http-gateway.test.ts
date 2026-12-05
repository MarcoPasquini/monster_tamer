import { describe, expect, it } from "bun:test";
import type { Species } from "@/features/catalog/domain/model/species";
import { listCatalogSpecies } from "./catalog-http-gateway";

const speciesResponse = {
	id: "51111111-1111-4111-8111-000000000001",
	code: "pyrokit",
	name: "Pyrokit",
	type: "FIRE",
	description: "An agile ember fox.",
	imageUrl: "https://cdn.monsters.test/species/pyrokit.svg",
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
			fetcher: async (input, init) => {
				requestedUrl = String(input);
				requestedInit = init;
				return Response.json({ species: [speciesResponse] });
			},
		});

		expect(requestedUrl).toBe("https://game.test/api/v1/catalog/species");
		expect(requestedInit?.cache).toBe("no-store");
		expect(requestedInit?.headers).toEqual({
			Accept: "application/json",
			Authorization: "Bearer field-access-token",
		});
		expect(species).toEqual([speciesResponse]);
	});

	it("rejects unsuccessful catalog responses", async () => {
		await expect(
			listCatalogSpecies({
				accessToken: "expired-token",
				baseUrl: "https://game.test",
				fetcher: async () => new Response(null, { status: 401 }),
			}),
		).rejects.toThrow("Catalog request failed with status 401.");
	});
});
