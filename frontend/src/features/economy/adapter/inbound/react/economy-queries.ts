import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { economyGateway } from "@/features/economy/config/economy";
import type { EncounterSettlementStatusRecord } from "@/features/economy/domain/model/settlement";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export const ECONOMY_SETTLEMENT_POLL_INTERVAL_MS = 1_000;

export function isEconomySettlementNotCreatedYet(error: unknown): boolean {
	return (
		error instanceof ApiError &&
		error.status === 404 &&
		error.code === "SETTLEMENT_NOT_FOUND"
	);
}

export function isEconomySettlementInFlight(
	data: EncounterSettlementStatusRecord | undefined,
	error: unknown,
): boolean {
	if (data) {
		return data.status === "PENDING" || data.status === "COLLECTION_APPLIED";
	}
	return isEconomySettlementNotCreatedYet(error);
}

export function getEconomySettlementRefetchInterval(
	data: EncounterSettlementStatusRecord | undefined,
	error: unknown,
): number | false {
	return isEconomySettlementInFlight(data, error)
		? ECONOMY_SETTLEMENT_POLL_INTERVAL_MS
		: false;
}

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
		staleTime: 0,
	});
}

export function upgradeQuoteQueryOptions(
	auth: AuthUseCases,
	ownedMonsterId: string,
) {
	return queryOptions({
		queryKey: gameQueryKeys.upgradeQuote(ownedMonsterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				economyGateway.getUpgradeQuote(accessToken, ownedMonsterId),
			),
	});
}

export function encounterSettlementStatusQueryOptions(
	auth: AuthUseCases,
	encounterId: string,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.encounterSettlement(encounterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				economyGateway.getEncounterSettlementStatus(accessToken, encounterId),
			),
		enabled,
		staleTime: 0,
		retry: (failureCount, error) =>
			!isEconomySettlementNotCreatedYet(error) && failureCount < 1,
		refetchInterval: (query) =>
			getEconomySettlementRefetchInterval(query.state.data, query.state.error),
	});
}

export function purchaseAffectedQueryKeys(ownedMonsterId: string) {
	return [
		gameQueryKeys.ownedMonster(ownedMonsterId),
		gameQueryKeys.roster,
		gameQueryKeys.currentTeam,
		gameQueryKeys.wallet,
		gameQueryKeys.upgradeQuote(ownedMonsterId),
	] as const;
}
