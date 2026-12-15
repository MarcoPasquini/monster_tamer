import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { listCatalogSpecies } from "@/features/catalog/adapter/outbound/http/catalog-http-gateway";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function catalogSpeciesQueryOptions(auth: AuthUseCases) {
	return queryOptions({
		queryKey: gameQueryKeys.catalogSpecies,
		queryFn: async () =>
			listCatalogSpecies({ accessToken: await requireAccessToken(auth) }),
		staleTime: 5 * 60 * 1000,
	});
}
