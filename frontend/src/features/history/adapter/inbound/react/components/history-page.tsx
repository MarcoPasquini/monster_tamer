import { useQuery } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { ArrowLeft, ArrowRight, ChevronRight } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	encounterHistoryListQueryOptions,
	HISTORY_PAGE_SIZE,
} from "@/features/history/adapter/inbound/react/history-queries";
import type {
	EncounterHistorySummary,
	HistoryOutcome,
} from "@/features/history/domain/model/encounter-history";

const outcomes: Array<{ value: HistoryOutcome; label: string }> = [
	{ value: "VICTORY", label: "Victory" },
	{ value: "DEFEAT", label: "Defeat" },
	{ value: "FLIGHT", label: "Flight" },
];

export function formatHistoryDate(value: string) {
	return new Intl.DateTimeFormat(undefined, {
		dateStyle: "medium",
		timeStyle: "short",
	}).format(new Date(value));
}

export function getOutcomeLabel(outcome: HistoryOutcome) {
	return outcome.charAt(0) + outcome.slice(1).toLowerCase();
}

interface HistoryPageProps {
	outcome?: HistoryOutcome;
	offset: number;
	onFiltersChange: (
		outcome: HistoryOutcome | undefined,
		offset: number,
	) => void;
}

export function HistoryPage({
	outcome,
	offset,
	onFiltersChange,
}: HistoryPageProps) {
	const { useCases } = useAuth();
	const historyQuery = useQuery(
		encounterHistoryListQueryOptions(useCases, outcome, offset),
	);
	const history = historyQuery.data;

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="grid border-x border-b lg:grid-cols-[1fr_18rem]">
				<div className="px-5 py-10 sm:px-8 sm:py-12 lg:px-10 lg:py-14">
					<p className="text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
						Field archive / Settled encounters
					</p>
					<h1 className="mt-7 text-[clamp(3rem,7vw,6.5rem)] leading-[0.88] font-medium tracking-[-0.075em] uppercase">
						Encounter
						<br />
						<span className="text-muted-foreground">History.</span>
					</h1>
					<p className="mt-7 max-w-lg text-xs leading-6 text-muted-foreground">
						Review your past opponents, team snapshots, rewards, and collection
						consequences.
					</p>
				</div>
				<div className="flex items-end justify-between border-t px-5 py-6 sm:px-8 lg:flex-col lg:items-start lg:justify-between lg:border-t-0 lg:border-l lg:px-8 lg:py-10">
					<div>
						<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
							Recorded encounters
						</p>
						<p className="mt-2 text-4xl font-medium tracking-[-0.06em]">
							{history ? String(history.totalCount).padStart(2, "0") : "––"}
						</p>
					</div>
					<p className="text-right text-[0.5rem] leading-5 tracking-[0.12em] text-muted-foreground uppercase lg:text-left">
						Newest first
						<br />
						Immutable records
					</p>
				</div>
			</section>

			<section
				className="border-x border-b px-5 py-6 sm:px-8 lg:px-10"
				aria-label="History filters"
			>
				<div className="flex flex-wrap items-end justify-between gap-4">
					<div>
						<label
							htmlFor="history-outcome"
							className="block text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase"
						>
							Filter by outcome
						</label>
						<select
							id="history-outcome"
							value={outcome ?? ""}
							onChange={(event) =>
								onFiltersChange(
									event.target.value
										? (event.target.value as HistoryOutcome)
										: undefined,
									0,
								)
							}
							className="mt-2 h-11 min-w-44 border bg-background px-3 text-xs outline-none focus-visible:ring-1 focus-visible:ring-ring"
						>
							<option value="">All outcomes</option>
							{outcomes.map((item) => (
								<option key={item.value} value={item.value}>
									{item.label}
								</option>
							))}
						</select>
					</div>
					{history && (
						<p className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
							{history.totalCount === 0
								? "No records"
								: `${history.offset + 1}–${Math.min(history.offset + history.entries.length, history.totalCount)} of ${history.totalCount}`}
						</p>
					)}
				</div>
			</section>

			<section
				className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
				aria-label="Past encounters"
			>
				{historyQuery.isPending || !history ? (
					<p
						className="py-16 text-center text-xs text-muted-foreground"
						role="status"
					>
						Loading your encounter archive…
					</p>
				) : historyQuery.isError ? (
					<SectionError
						title="Your encounter history could not be loaded."
						isRetrying={historyQuery.isFetching}
						onRetry={() => void historyQuery.refetch()}
					/>
				) : history.entries.length === 0 ? (
					<div className="py-16 text-center">
						<h2 className="text-2xl tracking-[-0.05em]">
							No encounters found.
						</h2>
						<p className="mt-3 text-xs leading-6 text-muted-foreground">
							{outcome
								? "Try another outcome filter to review different records."
								: "Completed encounters will appear here after their results are settled."}
						</p>
						{!outcome && (
							<Button className="mt-6" render={<Link to="/encounters" />}>
								Find an encounter
							</Button>
						)}
					</div>
				) : (
					<ol className="divide-y border-y">
						{history.entries.map((entry) => (
							<HistoryEntry key={entry.encounterId} entry={entry} />
						))}
					</ol>
				)}
			</section>

			{history && history.totalCount > HISTORY_PAGE_SIZE && (
				<nav
					className="flex items-center justify-between border-x border-b px-5 py-4 sm:px-8 lg:px-10"
					aria-label="History pages"
				>
					<Button
						variant="outline"
						size="sm"
						disabled={offset === 0 || historyQuery.isFetching}
						onClick={() =>
							onFiltersChange(outcome, Math.max(0, offset - HISTORY_PAGE_SIZE))
						}
					>
						<ArrowLeft aria-hidden="true" />
						Newer
					</Button>
					<span className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
						Page {Math.floor(offset / HISTORY_PAGE_SIZE) + 1} of{" "}
						{Math.ceil(history.totalCount / HISTORY_PAGE_SIZE)}
					</span>
					<Button
						variant="outline"
						size="sm"
						disabled={!history.hasMore || historyQuery.isFetching}
						onClick={() => onFiltersChange(outcome, offset + HISTORY_PAGE_SIZE)}
					>
						Older
						<ArrowRight aria-hidden="true" />
					</Button>
				</nav>
			)}
		</main>
	);
}

function HistoryEntry({ entry }: { entry: EncounterHistorySummary }) {
	const consequences = [
		entry.consequences.acquiredMonster
			? `Acquired ${entry.consequences.acquiredMonster.speciesName}`
			: null,
		entry.consequences.upgradedMonster
			? `Upgraded ${entry.consequences.upgradedMonster.speciesName}`
			: null,
		entry.consequences.lostMonsters.length > 0
			? `${entry.consequences.lostMonsters.length} lost`
			: null,
		entry.consequences.knockedDownMonsters.length > 0
			? `${entry.consequences.knockedDownMonsters.length} knocked down`
			: null,
	].filter((item): item is string => item !== null);

	return (
		<li>
			<Link
				to="/history/$encounterId"
				params={{ encounterId: entry.encounterId }}
				className="group grid gap-5 py-6 outline-none focus-visible:bg-secondary/50 sm:grid-cols-[auto_1fr_auto] sm:items-center"
			>
				<img
					src={entry.opponent.imageUrl}
					alt=""
					className="size-20 object-contain sm:size-24"
				/>
				<div className="min-w-0">
					<div className="flex flex-wrap items-center gap-x-3 gap-y-1">
						<p className="text-lg font-medium tracking-[-0.03em] uppercase">
							{entry.opponent.speciesName}
						</p>
						<span
							className={`border px-2 py-1 text-[0.5rem] tracking-[0.12em] uppercase ${entry.outcome === "VICTORY" ? "border-success text-success" : entry.outcome === "DEFEAT" ? "border-destructive text-destructive" : "text-muted-foreground"}`}
						>
							{getOutcomeLabel(entry.outcome)}
						</span>
					</div>
					<time
						dateTime={entry.completedAt}
						className="mt-2 block text-[0.5625rem] tracking-[0.08em] text-muted-foreground uppercase"
					>
						{formatHistoryDate(entry.completedAt)}
					</time>
					<p className="mt-3 text-xs text-muted-foreground">
						Level {entry.opponent.level} · {entry.totalTurns} turns ·{" "}
						{entry.rewards.totalCoins} coins
					</p>
					<p className="mt-2 text-xs leading-5 text-muted-foreground">
						Team: {entry.team.map((member) => member.speciesName).join(", ")}
					</p>
					<p className="mt-1 text-xs leading-5 text-muted-foreground">
						{consequences.length > 0
							? consequences.join(" · ")
							: "No collection changes"}
					</p>
				</div>
				<ChevronRight
					className="hidden size-5 text-muted-foreground transition-transform group-hover:translate-x-1 sm:block"
					aria-hidden="true"
				/>
			</Link>
		</li>
	);
}
