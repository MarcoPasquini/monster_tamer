import type {
	ActiveEncounter,
	Encounter,
	EncounterActionCommand,
	EncounterActionLog,
	EncounterActionResult,
	EncounterOptions,
	GenerateOptionsCommand,
	StartEncounterCommand,
} from "@/features/encounter/domain/model/encounter";
import { resolveCatalogAssetUrl } from "@/lib/http/catalog-assets";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";
import {
	activeEncounterResponseSchema,
	encounterActionLogResponseSchema,
	encounterActionResponseSchema,
	encounterOptionsResponseSchema,
	encounterResponseSchema,
} from "./dto/encounter-dto";

interface EncounterHttpGatewayConfig {
	baseUrl?: string;
	proxyCatalogAssets?: boolean;
	fetcher?: Fetcher;
}

interface AccessTokenRequest {
	accessToken: string;
}

interface GenerateOptionsRequest extends AccessTokenRequest {
	command: GenerateOptionsCommand;
}

interface StartEncounterRequest extends AccessTokenRequest {
	command: StartEncounterCommand;
}

interface ExecuteActionRequest extends AccessTokenRequest {
	command: EncounterActionCommand;
}

export function createEncounterHttpGateway({
	baseUrl,
	proxyCatalogAssets = import.meta.env.DEV,
	fetcher,
}: EncounterHttpGatewayConfig = {}) {
	const resolveImage = (imageUrl: string) =>
		resolveCatalogAssetUrl(imageUrl, proxyCatalogAssets);
	const mapEncounter = (encounter: Encounter): Encounter => ({
		...encounter,
		teamMonsters: encounter.teamMonsters.map((monster) => ({
			...monster,
			imageUrl: resolveImage(monster.imageUrl),
		})),
		opponent: {
			...encounter.opponent,
			imageUrl: resolveImage(encounter.opponent.imageUrl),
		},
	});
	const mapOptions = (options: EncounterOptions): EncounterOptions => ({
		...options,
		options: options.options.map((option) => ({
			...option,
			imageUrl: resolveImage(option.imageUrl),
		})),
	});

	return {
		async generateOptions({
			accessToken,
			command,
		}: GenerateOptionsRequest): Promise<EncounterOptions> {
			const options = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/encounters/options",
				method: "POST",
				headers: { "Idempotency-Key": command.idempotencyKey },
				schema: encounterOptionsResponseSchema,
			});
			return mapOptions(options);
		},
		async getActiveEncounter({
			accessToken,
		}: AccessTokenRequest): Promise<ActiveEncounter> {
			const active = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/encounters/active",
				schema: activeEncounterResponseSchema,
			});
			return {
				...active,
				encounter: active.encounter ? mapEncounter(active.encounter) : null,
			};
		},
		async getEncounter(
			accessToken: string,
			encounterId: string,
		): Promise<Encounter> {
			const encounter = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/encounters/${encodeURIComponent(encounterId)}`,
				schema: encounterResponseSchema,
			});
			return mapEncounter(encounter);
		},
		async startEncounter({
			accessToken,
			command,
		}: StartEncounterRequest): Promise<Encounter> {
			const encounter = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/encounters",
				method: "POST",
				headers: { "Idempotency-Key": command.idempotencyKey },
				body: {
					optionGenerationId: command.optionGenerationId,
					selectedSpeciesId: command.selectedSpeciesId,
				},
				schema: encounterResponseSchema,
			});
			return mapEncounter(encounter);
		},
		async executeAction({
			accessToken,
			command,
		}: ExecuteActionRequest): Promise<EncounterActionResult> {
			const result = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/encounters/${encodeURIComponent(command.encounterId)}/actions`,
				method: "POST",
				headers: { "Idempotency-Key": command.commandId },
				body: {
					commandId: command.commandId,
					expectedVersion: command.expectedVersion,
					type: command.type,
					...(command.type === "ATTACK"
						? { abilityId: command.abilityId }
						: {}),
					...(command.type === "SWITCH"
						? { targetOwnedMonsterId: command.targetOwnedMonsterId }
						: {}),
				},
				schema: encounterActionResponseSchema,
			});
			return { ...result, encounter: mapEncounter(result.encounter) };
		},
		listActions(
			accessToken: string,
			encounterId: string,
		): Promise<EncounterActionLog> {
			return gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/encounters/${encodeURIComponent(encounterId)}/actions`,
				schema: encounterActionLogResponseSchema,
			});
		},
	};
}

export type EncounterGateway = ReturnType<typeof createEncounterHttpGateway>;
