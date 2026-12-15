import { queryOptions } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { encounterGateway } from "@/features/encounter/config/encounter";
import type { BattleMonster } from "@/features/encounter/domain/model/encounter";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function activeEncounterQueryOptions(
	auth: AuthUseCases,
	enabled = true,
) {
	return queryOptions({
		queryKey: gameQueryKeys.activeEncounter,
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				encounterGateway.getActiveEncounter({ accessToken }),
			),
		enabled,
		staleTime: 0,
	});
}

export function encounterQueryOptions(auth: AuthUseCases, encounterId: string) {
	return queryOptions({
		queryKey: gameQueryKeys.encounter(encounterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				encounterGateway.getEncounter(accessToken, encounterId),
			),
		staleTime: 0,
	});
}

export function encounterActionsQueryOptions(
	auth: AuthUseCases,
	encounterId: string,
) {
	return queryOptions({
		queryKey: gameQueryKeys.encounterActions(encounterId),
		queryFn: () =>
			requireAccessToken(auth).then((accessToken) =>
				encounterGateway.listActions(accessToken, encounterId),
			),
		staleTime: 0,
	});
}

interface EncounterReference {
	encounterId: string;
	teamMonsters: Array<Pick<BattleMonster, "ownedMonsterId">>;
}

export function settlementAppliedQueryKeys(
	encounter: EncounterReference,
	extraMonsterIds: string[] = [],
) {
	const monsterIds = Array.from(
		new Set([
			...encounter.teamMonsters.map((monster) => monster.ownedMonsterId),
			...extraMonsterIds,
		]),
	);
	return [
		gameQueryKeys.activeEncounter,
		gameQueryKeys.roster,
		gameQueryKeys.currentTeam,
		gameQueryKeys.wallet,
		gameQueryKeys.encounterHistory,
		gameQueryKeys.settledEncounter(encounter.encounterId),
		...monsterIds.map((ownedMonsterId) =>
			gameQueryKeys.ownedMonster(ownedMonsterId),
		),
	] as const;
}

export function encounterCompletionAffectedQueryKeys(
	encounter: EncounterReference,
) {
	return [
		gameQueryKeys.activeEncounter,
		gameQueryKeys.encounter(encounter.encounterId),
		gameQueryKeys.encounterActions(encounter.encounterId),
		gameQueryKeys.roster,
		gameQueryKeys.currentTeam,
		gameQueryKeys.wallet,
		gameQueryKeys.encounterHistory,
		gameQueryKeys.settledEncounter(encounter.encounterId),
		gameQueryKeys.encounterSettlement(encounter.encounterId),
		...encounter.teamMonsters.map((monster) =>
			gameQueryKeys.ownedMonster(monster.ownedMonsterId),
		),
	] as const;
}
