import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, Navigate } from "@tanstack/react-router";
import { CheckCircle2, RotateCcw } from "lucide-react";
import { useEffect, useRef } from "react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { encounterSettlementStatusQueryOptions } from "@/features/economy/adapter/inbound/react/economy-queries";
import { getEncounterErrorMessage } from "@/features/encounter/adapter/inbound/react/encounter-error-message";
import {
	encounterQueryOptions,
	settlementAppliedQueryKeys,
} from "@/features/encounter/adapter/inbound/react/encounter-queries";
import { usePendingSettlementStore } from "@/features/encounter/adapter/inbound/react/pending-settlement-store";
import {
	getOutcomeLabel,
	isEncounterTerminal,
} from "@/features/encounter/domain/model/battle-view";
import {
	isSettlementPending,
	settledEncounterQueryOptions,
} from "@/features/history/adapter/inbound/react/history-queries";
import { SettledResult } from "./settled-result";

interface EncounterResultPageProps {
	encounterId: string;
}

export function EncounterResultPage({ encounterId }: EncounterResultPageProps) {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const encounterQuery = useQuery(encounterQueryOptions(useCases, encounterId));
	const terminal = encounterQuery.data
		? isEncounterTerminal(encounterQuery.data)
		: false;
	const settlementQuery = useQuery(
		encounterSettlementStatusQueryOptions(useCases, encounterId, terminal),
	);
	const settlementFailed = settlementQuery.data?.status === "FAILED";
	const historyQuery = useQuery(
		settledEncounterQueryOptions(
			useCases,
			encounterId,
			terminal && !settlementFailed,
		),
	);
	const invalidatedHistoryRef = useRef<string | null>(null);

	useEffect(() => {
		if (!encounterQuery.data || !terminal) {
			return;
		}
		const settlementStatus = settlementQuery.data?.status;
		if (
			!historyQuery.data &&
			settlementStatus !== "COMPLETED" &&
			settlementStatus !== "FAILED"
		) {
			usePendingSettlementStore.getState().track({
				encounterId: encounterQuery.data.encounterId,
				teamMonsterIds: encounterQuery.data.teamMonsters.map(
					(monster) => monster.ownedMonsterId,
				),
			});
		}
	}, [
		encounterQuery.data,
		historyQuery.data,
		settlementQuery.data?.status,
		terminal,
	]);

	useEffect(() => {
		if (!historyQuery.data || !encounterQuery.data) {
			return;
		}
		if (invalidatedHistoryRef.current === encounterId) {
			return;
		}
		invalidatedHistoryRef.current = encounterId;
		const { acquiredMonster, upgradedMonster } = historyQuery.data.consequences;
		const extraMonsterIds = [
			acquiredMonster?.ownedMonsterId,
			upgradedMonster?.ownedMonsterId,
		].filter((id): id is string => Boolean(id));
		for (const queryKey of settlementAppliedQueryKeys(
			encounterQuery.data,
			extraMonsterIds,
		)) {
			void queryClient.invalidateQueries({ queryKey });
		}
	}, [encounterId, encounterQuery.data, historyQuery.data, queryClient]);

	if (encounterQuery.isPending) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]" role="status">
					Recovering the encounter result…
				</h1>
			</main>
		);
	}
	if (encounterQuery.isError) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]">Result unavailable</h1>
				<p className="mt-4 text-xs text-destructive" role="alert">
					{getEncounterErrorMessage(encounterQuery.error)}
				</p>
				<Button
					variant="outline"
					className="mt-6"
					disabled={encounterQuery.isFetching}
					onClick={() => void encounterQuery.refetch()}
				>
					<RotateCcw aria-hidden="true" />
					Retry encounter result
				</Button>
			</main>
		);
	}

	const encounter = encounterQuery.data;
	if (!isEncounterTerminal(encounter)) {
		return (
			<Navigate
				to="/encounters/$encounterId"
				params={{ encounterId }}
				replace
			/>
		);
	}
	const result = encounter.immediateResult;
	const flightPenalty = encounter.flightPenaltyMonsterId
		? encounter.teamMonsters.find(
				(monster) =>
					monster.ownedMonsterId === encounter.flightPenaltyMonsterId,
			)
		: undefined;
	const settlementPending =
		!settlementFailed &&
		(isSettlementPending(historyQuery.error) ||
			settlementQuery.data?.status === "PENDING" ||
			settlementQuery.data?.status === "COLLECTION_APPLIED");
	const isSettling =
		!settlementFailed &&
		!historyQuery.data &&
		(settlementPending || historyQuery.isPending || historyQuery.isFetching);

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="border-x border-b px-5 py-10 sm:px-8 sm:py-12 lg:px-10">
				<p className="flex items-center gap-2 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
					<CheckCircle2 className="size-4" aria-hidden="true" />
					Encounter complete / Result recorded by Encounter
				</p>
				<h1 className="mt-6 text-[clamp(3.5rem,8vw,8rem)] leading-[0.9] font-medium tracking-[-0.08em] uppercase">
					{getOutcomeLabel(encounter.status)}.
				</h1>
				<p className="mt-6 max-w-xl text-xs leading-6 text-muted-foreground">
					Wild {encounter.opponent.speciesName} / Level{" "}
					{encounter.opponent.level} / Threat +{encounter.threshold} /{" "}
					{result?.totalTurns ?? encounter.turnNumber} turns
				</p>
				{flightPenalty && (
					<p className="mt-5 border-l-2 border-destructive pl-4 text-xs leading-6 text-destructive">
						Flight penalized {flightPenalty.speciesName}. The final collection
						consequence appears after settlement.
					</p>
				)}
			</section>

			<section
				className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
				aria-labelledby="result-team-title"
			>
				<div className="flex items-center justify-between gap-4">
					<h2
						id="result-team-title"
						className="text-[0.625rem] tracking-[0.14em] uppercase"
					>
						Team health at battle end
					</h2>
					<span className="text-[0.5rem] text-muted-foreground uppercase">
						Persistent HP snapshot
					</span>
				</div>
				<ol className="mt-5 grid gap-px border bg-border sm:grid-cols-3">
					{encounter.teamMonsters.map((monster) => (
						<li key={monster.ownedMonsterId} className="bg-background p-4">
							<div className="flex items-center gap-3">
								<img
									src={monster.imageUrl}
									alt=""
									className="size-14 object-contain"
								/>
								<div>
									<p className="text-xs font-semibold uppercase">
										{monster.speciesName}
									</p>
									<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
										Level {monster.level} / Slot {monster.slotPosition}
									</p>
								</div>
							</div>
							<p
								className={`mt-4 text-xs ${monster.alive ? "" : "text-destructive"}`}
							>
								{monster.currentHp} / {monster.maxHp} HP /{" "}
								{monster.alive ? "Standing" : "Exhausted"}
							</p>
						</li>
					))}
				</ol>
			</section>

			{historyQuery.data ? (
				<SettledResult history={historyQuery.data} />
			) : settlementFailed ? (
				<section
					className="border-x border-b px-5 py-10 sm:px-8 lg:px-10"
					aria-labelledby="settlement-failed-title"
					role="alert"
				>
					<h2
						id="settlement-failed-title"
						className="text-xl font-medium tracking-[-0.04em] text-destructive uppercase"
					>
						Settlement could not be applied
					</h2>
					<p className="mt-4 max-w-xl text-xs leading-6 text-muted-foreground">
						The battle finished, but Collection and Economy rejected the final
						settlement. No coins or collection changes were applied for this
						encounter; review your current collection and team before starting a
						new battle.
					</p>
				</section>
			) : isSettling ? (
				<section
					className="border-x border-b px-5 py-10 sm:px-8 lg:px-10"
					aria-labelledby="settlement-pending-title"
				>
					<h2
						id="settlement-pending-title"
						className="text-xl font-medium tracking-[-0.04em] uppercase"
						role="status"
					>
						{settlementQuery.data?.status === "COLLECTION_APPLIED"
							? "Collection changes applied; finalizing rewards and history…"
							: "Settling rewards and collection changes…"}
					</h2>
					<p className="mt-4 max-w-xl text-xs leading-6 text-muted-foreground">
						The battle is complete. Economy, Collection, and History are
						recording the final result; this panel updates when that immutable
						record arrives.
					</p>
				</section>
			) : historyQuery.isError ? (
				<section className="border-x border-b px-5 py-8 sm:px-8 lg:px-10">
					<SectionError
						title="The final rewards and collection consequences are temporarily unavailable."
						isRetrying={historyQuery.isFetching}
						onRetry={() => void historyQuery.refetch()}
					/>
				</section>
			) : null}

			<footer className="flex flex-wrap gap-3 border-x border-b px-5 py-6 sm:px-8 lg:px-10">
				<Button render={<Link to="/" />}>Return to Base Camp</Button>
				{isSettling ? (
					<Button variant="outline" disabled>
						Settling before next encounter…
					</Button>
				) : (
					<Button variant="outline" render={<Link to="/encounters" />}>
						Prepare next encounter
					</Button>
				)}
				<Button variant="ghost" render={<Link to="/collection" search={{}} />}>
					Review collection
				</Button>
			</footer>
		</main>
	);
}
