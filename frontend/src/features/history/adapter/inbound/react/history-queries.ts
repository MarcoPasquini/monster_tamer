import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { historyGateway } from "@/features/history/config/history";
import type { EncounterHistoryDetail } from "@/features/history/domain/model/encounter-history";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export const SETTLEMENT_POLL_INTERVAL_MS = 1_000;

export function isSettlementPending(error: unknown): boolean {
	return (
		error instanceof ApiError &&
		error.status === 404 &&
		error.code === "HISTORY_ENTRY_NOT_FOUND"
	);
}

export function getSettlementRefetchInterval(
	data: EncounterHistoryDetail | undefined,
	error: unknown,
): number | false {
	if (data) {
		return false;
	}
	return isSettlementPending(error) ? SETTLEMENT_POLL_INTERVAL_MS : false;
}

export function settledEncounterQueryOptions(
	auth: AuthUseCases,
	encounterId: string,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.settledEncounter(encounterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				historyGateway.getEncounterDetail(accessToken, encounterId),
			),
		enabled,
		retry: (failureCount, error) =>
			!isSettlementPending(error) && failureCount < 1,
		refetchInterval: (query) =>
			getSettlementRefetchInterval(query.state.data, query.state.error),
	});
}
