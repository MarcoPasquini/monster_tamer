import {
	ownedMonsterResponseSchema,
	rosterResponseSchema,
	teamResponseSchema,
} from "@/features/collection/adapter/outbound/http/dto/collection-dto";
import type {
	CurrentTeam,
	OwnedMonster,
	Roster,
} from "@/features/collection/domain/model/owned-monster";
import { resolveCatalogAssetUrl } from "@/lib/http/catalog-assets";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";

export interface SaveCurrentTeamRequest {
	accessToken: string;
	monsterIds: string[];
	expectedVersion: number;
}

interface CollectionHttpGatewayConfig {
	baseUrl?: string;
	proxyCatalogAssets?: boolean;
	fetcher?: Fetcher;
}

export function createCollectionHttpGateway({
	baseUrl,
	proxyCatalogAssets = import.meta.env.DEV,
	fetcher,
}: CollectionHttpGatewayConfig = {}) {
	const resolveImage = (imageUrl: string) =>
		resolveCatalogAssetUrl(imageUrl, proxyCatalogAssets);
	const mapTeam = (team: CurrentTeam): CurrentTeam => ({
		...team,
		slots: team.slots.map((slot) => ({
			...slot,
			monster: {
				...slot.monster,
				imageUrl: resolveImage(slot.monster.imageUrl),
			},
		})),
	});

	return {
		async listRoster(accessToken: string): Promise<Roster> {
			const roster = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/roster/monsters",
				schema: rosterResponseSchema,
			});
			return {
				...roster,
				monsters: roster.monsters.map((monster) => ({
					...monster,
					imageUrl: resolveImage(monster.imageUrl),
				})),
			};
		},
		async getOwnedMonster(
			accessToken: string,
			ownedMonsterId: string,
		): Promise<OwnedMonster> {
			const monster = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/roster/monsters/${encodeURIComponent(ownedMonsterId)}`,
				schema: ownedMonsterResponseSchema,
			});
			return { ...monster, imageUrl: resolveImage(monster.imageUrl) };
		},
		async getCurrentTeam(accessToken: string): Promise<CurrentTeam> {
			const team = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/teams/current",
				schema: teamResponseSchema,
			});
			return mapTeam(team);
		},
		async saveCurrentTeam({
			accessToken,
			monsterIds,
			expectedVersion,
		}: SaveCurrentTeamRequest): Promise<CurrentTeam> {
			const team = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/teams/current",
				method: "PUT",
				body: { monsterIds, expectedVersion },
				schema: teamResponseSchema,
			});
			return mapTeam(team);
		},
	};
}

export type CollectionGateway = ReturnType<typeof createCollectionHttpGateway>;
