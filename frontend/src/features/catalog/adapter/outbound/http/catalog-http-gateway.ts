import {
	speciesAsciiArtResponseSchema,
	speciesCatalogResponseSchema,
} from "@/features/catalog/adapter/outbound/http/dto/catalog-dto";
import type {
	Species,
	SpeciesAsciiArt,
} from "@/features/catalog/domain/model/species";
import { resolveCatalogAssetUrl } from "@/lib/http/catalog-assets";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";

interface ListCatalogSpeciesConfig {
	accessToken: string;
	baseUrl?: string;
	proxyCatalogAssets?: boolean;
	fetcher?: Fetcher;
}

export async function listCatalogSpecies({
	accessToken,
	baseUrl = import.meta.env.VITE_API_BASE_URL ?? "",
	proxyCatalogAssets = import.meta.env.DEV,
	fetcher = fetch,
}: ListCatalogSpeciesConfig): Promise<Species[]> {
	const body = await gameRequest({
		accessToken,
		baseUrl,
		fetcher,
		path: "/api/v1/catalog/species",
		schema: speciesCatalogResponseSchema,
	});
	return body.species.map((species) => ({
		...species,
		imageUrl: resolveCatalogAssetUrl(species.imageUrl, proxyCatalogAssets),
		asciiArtUrl: resolveCatalogAssetUrl(
			species.asciiArtUrl,
			proxyCatalogAssets,
		),
	}));
}

interface GetSpeciesAsciiArtConfig {
	asciiArtUrl: string;
	fetcher?: Fetcher;
}

export async function getSpeciesAsciiArt({
	asciiArtUrl,
	fetcher = fetch,
}: GetSpeciesAsciiArtConfig): Promise<SpeciesAsciiArt> {
	const response = await fetcher(asciiArtUrl, {
		cache: "force-cache",
		headers: { Accept: "application/json" },
	});

	if (!response.ok) {
		throw new Error(
			`Species ASCII art request failed with status ${response.status}.`,
		);
	}

	const body: unknown = await response.json();
	return speciesAsciiArtResponseSchema.parse(body);
}
