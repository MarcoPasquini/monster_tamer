import type {
	EncounterHistoryDetail,
	EncounterHistoryList,
	EncounterHistoryQuery,
	LostMonster,
	MonsterHeadline,
	SettledMonster,
} from "@/features/history/domain/model/encounter-history";
import { resolveCatalogAssetUrl } from "@/lib/http/catalog-assets";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";
import {
	encounterHistoryDetailResponseSchema,
	encounterHistoryListResponseSchema,
} from "./dto/history-dto";

interface HistoryHttpGatewayConfig {
	baseUrl?: string;
	proxyCatalogAssets?: boolean;
	fetcher?: Fetcher;
}

export function createHistoryHttpGateway({
	baseUrl,
	proxyCatalogAssets = import.meta.env.DEV,
	fetcher,
}: HistoryHttpGatewayConfig = {}) {
	const resolveImage = (imageUrl: string) =>
		resolveCatalogAssetUrl(imageUrl, proxyCatalogAssets);
	const mapSettledMonster = (monster: SettledMonster): SettledMonster => ({
		...monster,
		imageUrl: resolveImage(monster.imageUrl),
	});
	const mapLostMonster = (monster: LostMonster): LostMonster => ({
		...monster,
		imageUrl: resolveImage(monster.imageUrl),
	});

	return {
		async getEncounterList(
			accessToken: string,
			query: EncounterHistoryQuery,
		): Promise<EncounterHistoryList> {
			const parameters = new URLSearchParams({
				limit: String(query.limit),
				offset: String(query.offset),
			});
			if (query.outcome) {
				parameters.set("outcome", query.outcome);
			}
			const history = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/history/encounters?${parameters}`,
				schema: encounterHistoryListResponseSchema,
			});
			const mapHeadline = (monster: MonsterHeadline): MonsterHeadline => ({
				...monster,
				imageUrl: resolveImage(monster.imageUrl),
			});
			return {
				...history,
				entries: history.entries.map((entry) => ({
					...entry,
					opponent: {
						...entry.opponent,
						imageUrl: resolveImage(entry.opponent.imageUrl),
					},
					team: entry.team.map((monster) => ({
						...monster,
						imageUrl: resolveImage(monster.imageUrl),
					})),
					consequences: {
						...entry.consequences,
						acquiredMonster: entry.consequences.acquiredMonster
							? mapHeadline(entry.consequences.acquiredMonster)
							: null,
						upgradedMonster: entry.consequences.upgradedMonster
							? mapHeadline(entry.consequences.upgradedMonster)
							: null,
						lostMonsters: entry.consequences.lostMonsters.map(mapHeadline),
						knockedDownMonsters:
							entry.consequences.knockedDownMonsters.map(mapHeadline),
					},
				})),
			};
		},
		async getEncounterDetail(
			accessToken: string,
			encounterId: string,
		): Promise<EncounterHistoryDetail> {
			const history = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/history/encounters/${encodeURIComponent(encounterId)}`,
				schema: encounterHistoryDetailResponseSchema,
			});
			return {
				...history,
				opponent: {
					...history.opponent,
					imageUrl: resolveImage(history.opponent.imageUrl),
				},
				team: history.team.map((monster) => ({
					...monster,
					imageUrl: resolveImage(monster.imageUrl),
				})),
				consequences: {
					...history.consequences,
					acquiredMonster: history.consequences.acquiredMonster
						? mapSettledMonster(history.consequences.acquiredMonster)
						: null,
					upgradedMonster: history.consequences.upgradedMonster
						? mapSettledMonster(history.consequences.upgradedMonster)
						: null,
					lostMonsters: history.consequences.lostMonsters.map(mapLostMonster),
					knockedDownMonsters:
						history.consequences.knockedDownMonsters.map(mapSettledMonster),
				},
			};
		},
	};
}

export type HistoryGateway = ReturnType<typeof createHistoryHttpGateway>;
