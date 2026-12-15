import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, Navigate, useNavigate } from "@tanstack/react-router";
import { RotateCcw } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	getEncounterErrorMessage,
	isEncounterConflict,
	isUnknownEncounterOutcome,
} from "@/features/encounter/adapter/inbound/react/encounter-error-message";
import {
	encounterActionsQueryOptions,
	encounterCompletionAffectedQueryKeys,
	encounterQueryOptions,
} from "@/features/encounter/adapter/inbound/react/encounter-queries";
import { usePendingSettlementStore } from "@/features/encounter/adapter/inbound/react/pending-settlement-store";
import { encounterGateway } from "@/features/encounter/config/encounter";
import {
	formatTurnEvent,
	getActiveMonster,
	getOutcomeLabel,
	isEncounterTerminal,
} from "@/features/encounter/domain/model/battle-view";
import type {
	BattleMonster,
	EncounterActionCommand,
	OpponentBattle,
} from "@/features/encounter/domain/model/encounter";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";
import { BattleActions } from "./battle-actions";
import { HealthBar } from "./health-bar";
import { TurnLog } from "./turn-log";

interface BattlePageProps {
	encounterId: string;
}

export function BattlePage({ encounterId }: BattlePageProps) {
	const { useCases } = useAuth();
	const navigate = useNavigate();
	const queryClient = useQueryClient();
	const encounterQuery = useQuery(encounterQueryOptions(useCases, encounterId));
	const actionsQuery = useQuery(
		encounterActionsQueryOptions(useCases, encounterId),
	);
	const actionMutation = useMutation({
		mutationFn: async (command: EncounterActionCommand) =>
			encounterGateway.executeAction({
				accessToken: await requireAccessToken(useCases),
				command,
			}),
		onSuccess: async (result) => {
			const encounter = result.encounter;
			queryClient.setQueryData(
				gameQueryKeys.encounter(encounter.encounterId),
				encounter,
			);
			queryClient.setQueryData(gameQueryKeys.activeEncounter, {
				active: !isEncounterTerminal(encounter),
				encounter: isEncounterTerminal(encounter) ? null : encounter,
			});
			await queryClient.invalidateQueries({
				queryKey: gameQueryKeys.encounterActions(encounter.encounterId),
			});
			if (isEncounterTerminal(encounter)) {
				usePendingSettlementStore.getState().track({
					encounterId: encounter.encounterId,
					teamMonsterIds: encounter.teamMonsters.map(
						(monster) => monster.ownedMonsterId,
					),
				});
				await Promise.all(
					encounterCompletionAffectedQueryKeys(encounter).map((queryKey) =>
						queryClient.invalidateQueries({ queryKey }),
					),
				);
				await navigate({
					to: "/encounters/$encounterId/result",
					params: { encounterId: encounter.encounterId },
				});
			}
		},
		onError: async (error, command) => {
			if (isEncounterConflict(error)) {
				await Promise.all([
					queryClient.invalidateQueries({
						queryKey: gameQueryKeys.encounter(command.encounterId),
					}),
					queryClient.invalidateQueries({
						queryKey: gameQueryKeys.encounterActions(command.encounterId),
					}),
					queryClient.invalidateQueries({
						queryKey: gameQueryKeys.activeEncounter,
					}),
				]);
			}
		},
	});

	if (encounterQuery.isPending) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]" role="status">
					Recovering the authoritative battle state…
				</h1>
			</main>
		);
	}
	if (encounterQuery.isError) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]">Battle unavailable</h1>
				<p className="mt-4 text-xs leading-6 text-destructive" role="alert">
					{getEncounterErrorMessage(encounterQuery.error)}
				</p>
				<div className="mt-6 flex flex-wrap gap-3">
					<Button
						variant="outline"
						disabled={encounterQuery.isFetching}
						onClick={() => void encounterQuery.refetch()}
					>
						<RotateCcw aria-hidden="true" />
						Retry saved battle
					</Button>
					<Button variant="ghost" render={<Link to="/" />}>
						Return to Base Camp
					</Button>
				</div>
			</main>
		);
	}

	const encounter = encounterQuery.data;
	if (isEncounterTerminal(encounter)) {
		return (
			<Navigate
				to="/encounters/$encounterId/result"
				params={{ encounterId }}
				replace
			/>
		);
	}
	const activeMonster = getActiveMonster(encounter);
	const unknownOutcome =
		actionMutation.isError && isUnknownEncounterOutcome(actionMutation.error);
	const reconciling =
		actionMutation.isError &&
		isEncounterConflict(actionMutation.error) &&
		(encounterQuery.isFetching || actionsQuery.isFetching);
	const actionsDisabled =
		actionMutation.isPending || unknownOutcome || reconciling;
	const latestEvent = encounter.lastTurnSummary?.events.at(-1);

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="border-x border-b px-5 py-7 sm:px-8 lg:px-10">
				<div className="flex flex-wrap items-center justify-between gap-4">
					<Link
						to="/"
						className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring"
					>
						← Leave and resume from Base Camp
					</Link>
					<p className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase">
						Turn {encounter.turnNumber} / {getOutcomeLabel(encounter.status)}
					</p>
				</div>
				<h1 className="mt-6 text-[clamp(2.5rem,5vw,5rem)] leading-[0.95] font-medium tracking-[-0.065em] uppercase">
					Wild {encounter.opponent.speciesName}
				</h1>
			</section>

			<section
				className="grid border-x border-b lg:grid-cols-2"
				aria-label="Battle combatants"
			>
				<Combatant
					monster={encounter.opponent}
					label="Wild opponent"
					className="border-b lg:border-r lg:border-b-0"
				/>
				{activeMonster ? (
					<Combatant monster={activeMonster} label="Your active monster" />
				) : (
					<p className="p-8 text-xs text-destructive" role="alert">
						The active monster is missing from the saved team snapshot. Reload
						the battle before choosing another action.
					</p>
				)}
			</section>

			<div
				className="sr-only"
				role="status"
				aria-live="polite"
				aria-atomic="true"
			>
				{latestEvent ? formatTurnEvent(latestEvent, encounter) : ""}
			</div>
			{actionMutation.isPending && (
				<p
					className="border-x border-b px-5 py-3 text-xs text-muted-foreground"
					role="status"
				>
					Resolving the turn on the encounter service…
				</p>
			)}
			{actionMutation.isError && (
				<div className="border-x border-b px-5 py-5 sm:px-8" role="alert">
					<p className="text-xs leading-6 text-destructive">
						{getEncounterErrorMessage(actionMutation.error)}
					</p>
					{unknownOutcome && actionMutation.variables ? (
						<Button
							variant="outline"
							size="sm"
							className="mt-3"
							disabled={actionMutation.isPending}
							onClick={() => actionMutation.mutate(actionMutation.variables)}
						>
							Retry same battle action
						</Button>
					) : isEncounterConflict(actionMutation.error) ? (
						<Button
							variant="outline"
							size="sm"
							className="mt-3"
							disabled={reconciling}
							onClick={() => {
								void encounterQuery.refetch();
								void actionsQuery.refetch();
							}}
						>
							Reload authoritative battle
						</Button>
					) : null}
				</div>
			)}

			<BattleActions
				encounter={encounter}
				disabled={actionsDisabled || !activeMonster}
				onAction={(command) => actionMutation.mutate(command)}
			/>

			{actionsQuery.isPending ? (
				<p
					className="border-x border-b px-5 py-8 text-xs text-muted-foreground"
					role="status"
				>
					Loading the persisted turn log…
				</p>
			) : actionsQuery.isError ? (
				<div className="border-x border-b px-5 py-4 sm:px-8">
					<SectionError
						title="The persisted turn log is unavailable. Battle state is still current."
						isRetrying={actionsQuery.isFetching}
						onRetry={() => void actionsQuery.refetch()}
					/>
				</div>
			) : (
				<TurnLog
					encounter={encounter}
					actions={actionsQuery.data?.actions ?? []}
				/>
			)}
		</main>
	);
}

function Combatant({
	monster,
	label,
	className = "",
}: {
	monster: BattleMonster | OpponentBattle;
	label: string;
	className?: string;
}) {
	return (
		<article className={`px-5 py-8 sm:px-8 lg:px-10 ${className}`}>
			<div className="flex items-start justify-between gap-4">
				<div>
					<p className="text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase">
						{label} / {monster.elementType}
					</p>
					<h2 className="mt-2 text-2xl font-medium tracking-[-0.05em] uppercase">
						{monster.speciesName}
					</h2>
				</div>
				<p className="text-[0.625rem] tracking-[0.12em] uppercase">
					Level {monster.level}
				</p>
			</div>
			<img
				src={monster.imageUrl}
				alt={`${monster.speciesName}, ${label.toLowerCase()}`}
				className="mx-auto my-7 size-48 object-contain sm:size-56"
			/>
			<HealthBar
				currentHp={monster.currentHp}
				maxHp={monster.maxHp}
				label={monster.speciesName}
			/>
			<dl className="mt-5 grid grid-cols-2 gap-px border bg-border text-center">
				<div className="bg-background p-3">
					<dt className="text-[0.5rem] text-muted-foreground uppercase">
						Attack
					</dt>
					<dd className="mt-1 text-lg">{monster.attack}</dd>
				</div>
				<div className="bg-background p-3">
					<dt className="text-[0.5rem] text-muted-foreground uppercase">
						Speed
					</dt>
					<dd className="mt-1 text-lg">{monster.speed}</dd>
				</div>
			</dl>
		</article>
	);
}
