import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	encounterSettlementStatusQueryOptions,
	isEconomySettlementNotCreatedYet,
} from "@/features/economy/adapter/inbound/react/economy-queries";
import { settlementAppliedQueryKeys } from "@/features/encounter/adapter/inbound/react/encounter-queries";
import { usePendingSettlementStore } from "@/features/encounter/adapter/inbound/react/pending-settlement-store";
import { ApiError } from "@/lib/http/api-error";
import { gameQueryKeys } from "@/lib/query-keys";

export function PendingSettlementSync() {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const pending = usePendingSettlementStore((state) => state.pending);
	const clear = usePendingSettlementStore((state) => state.clear);
	const invalidatedRef = useRef<string | null>(null);

	const settlementQuery = useQuery(
		encounterSettlementStatusQueryOptions(
			useCases,
			pending?.encounterId ?? "",
			pending !== null,
		),
	);

	useEffect(() => {
		if (!pending) {
			return;
		}
		if (settlementQuery.data) {
			const { status, consequences } = settlementQuery.data;
			if (status === "COLLECTION_APPLIED" || status === "COMPLETED") {
				const marker = `${pending.encounterId}:${status}`;
				if (invalidatedRef.current !== marker) {
					invalidatedRef.current = marker;
					const extraMonsterIds = [
						consequences?.acquiredMonster?.ownedMonsterId,
						consequences?.upgradedMonster?.ownedMonsterId,
					].filter((id): id is string => Boolean(id));
					for (const queryKey of settlementAppliedQueryKeys(
						{
							encounterId: pending.encounterId,
							teamMonsters: pending.teamMonsterIds.map((ownedMonsterId) => ({
								ownedMonsterId,
							})),
						},
						extraMonsterIds,
					)) {
						void queryClient.invalidateQueries({ queryKey });
					}
					if (consequences?.upgradedMonster?.ownedMonsterId) {
						void queryClient.invalidateQueries({
							queryKey: gameQueryKeys.upgradeQuote(
								consequences.upgradedMonster.ownedMonsterId,
							),
						});
					}
				}
			}
			if (status === "COMPLETED" || status === "FAILED") {
				clear(pending.encounterId);
			}
			return;
		}
		if (
			settlementQuery.isError &&
			!isEconomySettlementNotCreatedYet(settlementQuery.error) &&
			settlementQuery.error instanceof ApiError &&
			settlementQuery.error.status !== undefined &&
			settlementQuery.error.status >= 400 &&
			settlementQuery.error.status < 500
		) {
			clear(pending.encounterId);
		}
	}, [
		clear,
		pending,
		queryClient,
		settlementQuery.data,
		settlementQuery.error,
		settlementQuery.isError,
	]);

	return null;
}
