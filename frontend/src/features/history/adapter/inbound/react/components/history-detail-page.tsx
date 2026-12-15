import { useQuery } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { ArrowLeft } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { SettledResult } from "@/features/encounter/adapter/inbound/react/components/settled-result";
import {
	formatHistoryDate,
	getOutcomeLabel,
} from "@/features/history/adapter/inbound/react/components/history-page";
import { settledEncounterQueryOptions } from "@/features/history/adapter/inbound/react/history-queries";

export function HistoryDetailPage({ encounterId }: { encounterId: string }) {
	const { useCases } = useAuth();
	const historyQuery = useQuery(
		settledEncounterQueryOptions(useCases, encounterId),
	);

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<div className="border-x border-b px-5 py-4 sm:px-8 lg:px-10">
				<Button
					variant="ghost"
					size="sm"
					render={<Link to="/history" search={{}} />}
				>
					<ArrowLeft aria-hidden="true" />
					Back to history
				</Button>
			</div>
			{historyQuery.isPending ? (
				<p
					className="border-x border-b px-5 py-20 text-center text-xs text-muted-foreground sm:px-8 lg:px-10"
					role="status"
				>
					Loading the encounter record…
				</p>
			) : historyQuery.isError ? (
				<section className="border-x border-b px-5 py-10 sm:px-8 lg:px-10">
					<h1 className="text-3xl tracking-[-0.05em]">
						Encounter record unavailable
					</h1>
					<p className="mt-3 text-xs leading-6 text-muted-foreground">
						This record may not exist, may not belong to you, or may still be
						settling.
					</p>
					<SectionError
						title="The encounter details could not be loaded."
						isRetrying={historyQuery.isFetching}
						onRetry={() => void historyQuery.refetch()}
					/>
				</section>
			) : (
				<>
					<section className="grid border-x border-b lg:grid-cols-[1fr_18rem]">
						<div className="px-5 py-10 sm:px-8 lg:px-10 lg:py-14">
							<p className="text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
								Archived encounter /{" "}
								{getOutcomeLabel(historyQuery.data.outcome)}
							</p>
							<h1 className="mt-7 text-[clamp(2.75rem,6vw,5.5rem)] leading-[0.9] font-medium tracking-[-0.07em] uppercase">
								{historyQuery.data.opponent.speciesName}
								<br />
								<span className="text-muted-foreground">Encounter.</span>
							</h1>
							<p className="mt-7 text-xs leading-6 text-muted-foreground">
								<time dateTime={historyQuery.data.completedAt}>
									{formatHistoryDate(historyQuery.data.completedAt)}
								</time>
								<br />
								{historyQuery.data.totalTurns} turns · Difficulty{" "}
								{historyQuery.data.threshold}
							</p>
						</div>
						<div className="border-t px-5 py-6 sm:px-8 lg:border-t-0 lg:border-l lg:px-8 lg:py-10">
							<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
								Final outcome
							</p>
							<p className="mt-2 text-3xl font-medium tracking-[-0.05em] uppercase">
								{getOutcomeLabel(historyQuery.data.outcome)}
							</p>
							<p className="mt-6 text-[0.5rem] leading-5 tracking-[0.12em] text-muted-foreground uppercase">
								Settled and recorded
								<br />
								Immutable snapshot
							</p>
						</div>
					</section>

					<div className="grid border-x border-b lg:grid-cols-[1fr_1.3fr]">
						<section
							className="px-5 py-8 sm:px-8 lg:px-10"
							aria-labelledby="opponent-title"
						>
							<h2
								id="opponent-title"
								className="text-[0.625rem] tracking-[0.14em] uppercase"
							>
								Opponent snapshot
							</h2>
							<img
								src={historyQuery.data.opponent.imageUrl}
								alt={historyQuery.data.opponent.speciesName}
								className="mt-6 size-40 object-contain"
							/>
							<p className="mt-4 text-xs text-muted-foreground uppercase">
								Level {historyQuery.data.opponent.level} ·{" "}
								{historyQuery.data.opponent.elementType}
							</p>
							<p className="mt-4 text-xs leading-6 text-muted-foreground">
								{historyQuery.data.opponent.description}
							</p>
							<dl className="mt-6 grid grid-cols-3 border-y text-xs">
								<div className="border-r py-4 pr-3">
									<dt className="text-muted-foreground">HP</dt>
									<dd className="mt-2">{historyQuery.data.opponent.maxHp}</dd>
								</div>
								<div className="border-r px-3 py-4">
									<dt className="text-muted-foreground">Attack</dt>
									<dd className="mt-2">{historyQuery.data.opponent.attack}</dd>
								</div>
								<div className="py-4 pl-3">
									<dt className="text-muted-foreground">Speed</dt>
									<dd className="mt-2">{historyQuery.data.opponent.speed}</dd>
								</div>
							</dl>
							<ul className="mt-5 space-y-3">
								{historyQuery.data.opponent.abilities.map((ability) => (
									<li key={ability.id} className="border-l pl-4">
										<p className="text-xs font-semibold uppercase">
											{ability.name} / {ability.power} power
										</p>
										<p className="mt-1 text-xs leading-5 text-muted-foreground">
											{ability.description} · {ability.accuracy}% accuracy
										</p>
									</li>
								))}
							</ul>
						</section>
						<section
							className="border-t px-5 py-8 sm:px-8 lg:border-t-0 lg:border-l lg:px-10"
							aria-labelledby="team-snapshot-title"
						>
							<h2
								id="team-snapshot-title"
								className="text-[0.625rem] tracking-[0.14em] uppercase"
							>
								Team used
							</h2>
							<ol className="mt-5 divide-y border-y">
								{historyQuery.data.team.map((member) => (
									<li key={member.ownedMonsterId} className="flex gap-4 py-5">
										<img
											src={member.imageUrl}
											alt=""
											className="size-20 shrink-0 object-contain"
										/>
										<div className="min-w-0">
											<p className="text-sm font-semibold uppercase">
												{member.slotPosition}. {member.speciesName}
											</p>
											<p className="mt-2 text-[0.5625rem] text-muted-foreground uppercase">
												Level {member.level} · {member.elementType}
											</p>
											<p className="mt-2 text-xs">
												HP {member.initialHp} → {member.remainingHp} /{" "}
												{member.maxHp}
											</p>
											<p className="mt-1 text-xs text-muted-foreground">
												Attack {member.attack} · Speed {member.speed}
											</p>
										</div>
									</li>
								))}
							</ol>
						</section>
					</div>
					<SettledResult history={historyQuery.data} />
				</>
			)}
		</main>
	);
}
