import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { collectionGateway } from "@/features/collection/config/collection";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function rosterQueryOptions(auth: AuthUseCases, enabled = true) {
	return queryOptions({
		queryKey: gameQueryKeys.roster,
		queryFn: () => requireAccessToken(auth).then(collectionGateway.listRoster),
		enabled,
		staleTime: 0,
	});
}

export function ownedMonsterQueryOptions(
	auth: AuthUseCases,
	ownedMonsterId: string,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.ownedMonster(ownedMonsterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				collectionGateway.getOwnedMonster(accessToken, ownedMonsterId),
			),
		enabled,
		staleTime: 0,
	});
}

export function currentTeamQueryOptions(auth: AuthUseCases, enabled = true) {
	return queryOptions({
		queryKey: gameQueryKeys.currentTeam,
		queryFn: () =>
			requireAccessToken(auth).then(collectionGateway.getCurrentTeam),
		enabled,
		staleTime: 0,
	});
}
