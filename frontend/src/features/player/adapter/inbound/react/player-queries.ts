import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { playerUseCases } from "@/features/player/config/player";
import { isInitializationInProgress } from "@/features/player/domain/model/player-profile";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function playerAvatarsQueryOptions(auth: AuthUseCases) {
	return queryOptions({
		queryKey: gameQueryKeys.playerAvatars,
		queryFn: () => requireAccessToken(auth).then(playerUseCases.getAvatars),
		staleTime: 60_000,
	});
}

export function playerSearchQueryOptions(auth: AuthUseCases, query: string) {
	return queryOptions({
		queryKey: gameQueryKeys.playerSearch(query),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				playerUseCases.searchPlayers(accessToken, query),
			),
		enabled: query.trim().length >= 2 && query.trim().length <= 32,
	});
}

export function friendsQueryOptions(auth: AuthUseCases) {
	return queryOptions({
		queryKey: gameQueryKeys.friends,
		queryFn: () => requireAccessToken(auth).then(playerUseCases.getFriends),
	});
}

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
