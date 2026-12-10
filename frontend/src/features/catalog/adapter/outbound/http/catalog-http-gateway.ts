import {
	speciesAsciiArtResponseSchema,
	speciesCatalogResponseSchema,
} from "@/features/catalog/adapter/outbound/http/dto/catalog-dto";
import type {
	Species,
	SpeciesAsciiArt,
} from "@/features/catalog/domain/model/species";

type Fetcher = (
	input: RequestInfo | URL,
	init?: RequestInit,
) => Promise<Response>;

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
	const normalizedBaseUrl = baseUrl.replace(/\/$/, "");
	const response = await fetcher(
		`${normalizedBaseUrl}/api/v1/catalog/species`,
		{
			cache: "no-store",
			headers: {
				Accept: "application/json",
				Authorization: `Bearer ${accessToken}`,
			},
		},
	);

	if (!response.ok) {
		throw new Error(`Catalog request failed with status ${response.status}.`);
	}

	const body: unknown = await response.json();
	return speciesCatalogResponseSchema.parse(body).species.map((species) => ({
		...species,
		imageUrl: resolveCatalogAssetUrl(species.imageUrl, proxyCatalogAssets),
		asciiArtUrl: resolveCatalogAssetUrl(
			species.asciiArtUrl,
			proxyCatalogAssets,
		),
	}));
}

function resolveCatalogAssetUrl(assetUrl: string, proxy: boolean): string {
	if (!proxy) {
		return assetUrl;
	}
	const url = new URL(assetUrl);
	if (!url.pathname.startsWith("/api/v1/catalog/assets/")) {
		return assetUrl;
	}
	return `${url.pathname}${url.search}`;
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
