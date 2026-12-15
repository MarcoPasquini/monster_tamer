import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { economyGateway } from "@/features/economy/config/economy";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function dailyBonusStatusQueryOptions(
	auth: AuthUseCases,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.dailyBonus,
		queryFn: () =>
			requireAccessToken(auth).then(economyGateway.getDailyBonusStatus),
		enabled,
	});
}

export function potionOptionsQueryOptions(auth: AuthUseCases) {
	return queryOptions({
		queryKey: gameQueryKeys.potions,
		queryFn: () =>
			requireAccessToken(auth).then(economyGateway.getPotionOptions),
		staleTime: 5 * 60 * 1000,
	});
}

export function walletQueryOptions(auth: AuthUseCases, enabled = true) {
	return queryOptions({
		queryKey: gameQueryKeys.wallet,
		queryFn: () => requireAccessToken(auth).then(economyGateway.getWallet),
		enabled,
	});
}
