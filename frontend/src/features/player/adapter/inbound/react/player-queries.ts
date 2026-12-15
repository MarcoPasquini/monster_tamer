import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { playerUseCases } from "@/features/player/config/player";
import { isInitializationInProgress } from "@/features/player/domain/model/player-profile";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function playerProfileQueryOptions(auth: AuthUseCases) {
	return queryOptions({
		queryKey: gameQueryKeys.playerProfile,
		queryFn: () => requireAccessToken(auth).then(playerUseCases.getMyProfile),
		staleTime: 30_000,
	});
}

export function playerInitializationQueryOptions(
	auth: AuthUseCases,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.playerInitialization,
		queryFn: () =>
			requireAccessToken(auth).then(playerUseCases.getInitializationStatus),
		enabled,
		refetchInterval: (query) =>
			query.state.data && isInitializationInProgress(query.state.data.status)
				? 5_000
				: false,
	});
}
