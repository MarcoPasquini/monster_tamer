import { speciesCatalogResponseSchema } from "@/features/catalog/adapter/outbound/http/dto/catalog-dto";
import type { Species } from "@/features/catalog/domain/model/species";

type Fetcher = (
	input: RequestInfo | URL,
	init?: RequestInit,
) => Promise<Response>;

interface ListCatalogSpeciesConfig {
	accessToken: string;
	baseUrl?: string;
	fetcher?: Fetcher;
}

export async function listCatalogSpecies({
	accessToken,
	baseUrl = import.meta.env.VITE_API_BASE_URL ?? "",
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
	return speciesCatalogResponseSchema.parse(body).species;
}
