import { useQuery } from "@tanstack/react-query";
import { Link, Navigate } from "@tanstack/react-router";
import { ArrowUpRight, RotateCcw, ShieldCheck } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { speciesStyle } from "@/features/catalog/adapter/inbound/react/components/species-theme";
import {
	currentTeamQueryOptions,
	rosterQueryOptions,
} from "@/features/collection/adapter/inbound/react/collection-queries";
import type {
	CurrentTeam,
	OwnedMonster,
} from "@/features/collection/domain/model/owned-monster";
import { walletQueryOptions } from "@/features/economy/adapter/inbound/react/economy-queries";
import { playerProfileQueryOptions } from "@/features/player/adapter/inbound/react/player-queries";

const teamValidationMessages: Record<string, string> = {
	TEAM_EMPTY: "Select at least one monster.",
	TEAM_TOO_LARGE: "A team can contain at most three monsters.",
	TEAM_DUPLICATE_MONSTER: "A monster can occupy only one team slot.",
	TEAM_MONSTER_MISSING:
		"One of the selected monsters is no longer in your collection.",
	TEAM_MONSTER_INELIGIBLE: "Remove or heal knocked-down monsters.",
};

export function BaseCampPage() {
	const { useCases } = useAuth();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));
	const initialized = profileQuery.data?.initialized ?? false;
	const rosterQuery = useQuery(rosterQueryOptions(useCases, initialized));
	const teamQuery = useQuery(currentTeamQueryOptions(useCases, initialized));
	const walletQuery = useQuery(walletQueryOptions(useCases, initialized));

	if (profileQuery.isPending) {
		return (
			<main className="flex min-h-[calc(100svh-5rem)] items-center px-5 sm:px-10">
				<div>
					<p className="text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
						Base camp / Restoring
					</p>
					<h1 className="mt-5 text-4xl tracking-[-0.06em]">
						Recovering your saved expedition…
					</h1>
				</div>
			</main>
		);
	}

	if (profileQuery.isError) {
		return (
			<main className="flex min-h-[calc(100svh-5rem)] items-center px-5 sm:px-10">
				<section>
					<p className="text-[0.625rem] tracking-[0.16em] text-destructive uppercase">
						Base camp / Unavailable
					</p>
					<h1 className="mt-5 text-4xl tracking-[-0.06em]">
						Your saved expedition is out of range.
					</h1>
					<p className="mt-5 max-w-md text-xs leading-6 text-muted-foreground">
						We could not load your player profile. Retry to distinguish a new
						game from an existing one.
					</p>
					<Button
						variant="outline"
						className="mt-6"
						disabled={profileQuery.isFetching}
						onClick={() => void profileQuery.refetch()}
					>
						<RotateCcw aria-hidden="true" />
						{profileQuery.isFetching ? "Reconnecting…" : "Retry profile"}
					</Button>
				</section>
			</main>
		);
	}

	if (!profileQuery.data.initialized) {
		return <Navigate to="/onboarding" replace />;
	}

	const profile = profileQuery.data;
	const team = teamQuery.data;

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="grid border-x border-b lg:grid-cols-[1.35fr_1fr]">
				<div className="flex flex-col justify-center px-5 py-12 sm:px-8 lg:px-10 lg:py-16">
					<p className="flex items-center gap-2 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
						<span className="size-1.5 bg-success" aria-hidden="true" />
						Saved expedition / Active
					</p>
					<h1 className="mt-7 text-[clamp(3rem,6vw,6rem)] leading-[0.9] font-medium tracking-[-0.075em] uppercase">
						Welcome,
						<br />
						<span className="text-muted-foreground">
							{profile.displayName ?? "Field Tamer"}.
						</span>
					</h1>
					<p className="mt-7 max-w-lg text-xs leading-6 text-muted-foreground">
						Your collection, current team, and field resources are synchronized
						with your saved game.
					</p>
					<Button className="mt-8 self-start" render={<Link to="/catalog" />}>
						Explore field catalog
						<ArrowUpRight aria-hidden="true" />
					</Button>
				</div>
				<dl className="grid grid-cols-3 border-t lg:border-t-0 lg:border-l">
					<div className="border-r px-3 py-6 sm:px-5 lg:px-6">
						<dt className="text-[0.5rem] leading-4 tracking-[0.12em] text-muted-foreground uppercase">
							Collection
						</dt>
						<dd className="mt-3 text-2xl font-medium tracking-[-0.06em] sm:text-4xl">
							{rosterQuery.data
								? String(rosterQuery.data.totalCount).padStart(2, "0")
								: "––"}
						</dd>
						<dd className="mt-2 text-[0.5rem] text-muted-foreground uppercase">
							Monsters
						</dd>
					</div>
					<div className="border-r px-3 py-6 sm:px-5 lg:px-6">
						<dt className="text-[0.5rem] leading-4 tracking-[0.12em] text-muted-foreground uppercase">
							Active team
						</dt>
						<dd className="mt-3 text-2xl font-medium tracking-[-0.06em] sm:text-4xl">
							{team ? String(team.slots.length).padStart(2, "0") : "––"}
						</dd>
						<dd className="mt-2 text-[0.5rem] text-muted-foreground uppercase">
							{team
								? team.valid
									? "Ready"
									: "Needs review"
								: teamQuery.isError
									? "Unavailable"
									: "Loading"}
						</dd>
					</div>
					<div className="px-3 py-6 sm:px-5 lg:px-6">
						<dt className="text-[0.5rem] leading-4 tracking-[0.12em] text-muted-foreground uppercase">
							Wallet
						</dt>
						<dd className="mt-3 text-2xl font-medium tracking-[-0.06em] sm:text-4xl">
							{walletQuery.data?.balanceCoins.toLocaleString() ?? "––"}
						</dd>
						<dd className="mt-2 text-[0.5rem] text-muted-foreground uppercase">
							Coins
						</dd>
					</div>
				</dl>
			</section>

			{walletQuery.isError && (
				<div className="border-x border-b px-5 py-4 sm:px-8 lg:px-10">
					<SectionError
						title="Your coin balance is unavailable."
						isRetrying={walletQuery.isFetching}
						onRetry={() => void walletQuery.refetch()}
					/>
				</div>
			)}

			<div className="grid border-x border-b lg:grid-cols-[1.45fr_1fr]">
				<section
					className="px-5 py-9 sm:px-8 lg:px-10"
					aria-labelledby="collection-title"
				>
					<div className="flex items-end justify-between gap-4 border-b pb-5">
						<div>
							<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
								Persistent collection
							</p>
							<h2
								id="collection-title"
								className="mt-2 text-2xl font-medium tracking-[-0.05em] uppercase"
							>
								Your monsters
							</h2>
						</div>
						{rosterQuery.data && (
							<p className="text-right text-[0.5rem] leading-5 tracking-[0.1em] text-muted-foreground uppercase">
								{rosterQuery.data.availableCount} available
								<br />
								{rosterQuery.data.knockedDownCount} knocked down
							</p>
						)}
					</div>
					<div className="pt-6">
						{rosterQuery.isPending ? (
							<p className="py-10 text-xs text-muted-foreground" role="status">
								Loading your saved collection…
							</p>
						) : rosterQuery.isError ? (
							<SectionError
								title="Your collection could not be loaded."
								isRetrying={rosterQuery.isFetching}
								onRetry={() => void rosterQuery.refetch()}
							/>
						) : rosterQuery.data.monsters.length === 0 ? (
							<p className="py-10 text-xs text-muted-foreground">
								Your collection is empty.
							</p>
						) : (
							<ol className="grid gap-px border bg-border sm:grid-cols-2 xl:grid-cols-3">
								{rosterQuery.data.monsters.map((monster) => (
									<OwnedMonsterCard key={monster.id} monster={monster} />
								))}
							</ol>
						)}
					</div>
				</section>

				<section
					className="border-t px-5 py-9 sm:px-8 lg:border-t-0 lg:border-l lg:px-10"
					aria-labelledby="team-title"
				>
					<div className="border-b pb-5">
						<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
							Encounter formation / 1–3
						</p>
						<h2
							id="team-title"
							className="mt-2 text-2xl font-medium tracking-[-0.05em] uppercase"
						>
							Current team
						</h2>
					</div>
					<div className="pt-6">
						{teamQuery.isPending ? (
							<p className="py-10 text-xs text-muted-foreground" role="status">
								Loading the active team…
							</p>
						) : teamQuery.isError ? (
							<SectionError
								title="Your active team could not be loaded."
								isRetrying={teamQuery.isFetching}
								onRetry={() => void teamQuery.refetch()}
							/>
						) : (
							<TeamSummary team={teamQuery.data} />
						)}
					</div>
				</section>
			</div>

			<footer className="flex flex-wrap items-center justify-between gap-2 border-x border-b px-5 py-4 text-[0.5rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-8 lg:px-10">
				<span>Base camp / Saved state</span>
				<span>Prepare → Encounter → Result → Progress</span>
			</footer>
		</main>
	);
}

function OwnedMonsterCard({ monster }: { monster: OwnedMonster }) {
	const healthPercent = Math.round((monster.currentHp / monster.maxHp) * 100);
	return (
		<li
			className="min-w-0 bg-background p-5"
			style={speciesStyle(monster.elementType)}
		>
			<div className="flex items-center justify-between gap-2 text-[0.5rem] tracking-[0.1em] text-muted-foreground uppercase">
				<span>{monster.elementType}</span>
				<span>Level {monster.level}</span>
			</div>
			<div className="mx-auto flex aspect-square max-w-44 items-center justify-center">
				<img
					src={monster.imageUrl}
					alt={monster.speciesName}
					className="size-full object-contain"
					loading="lazy"
					decoding="async"
				/>
			</div>
			<h3 className="text-lg font-medium tracking-[-0.04em] uppercase">
				{monster.speciesName}
			</h3>
			<p className="mt-1 text-[0.5625rem] tracking-[0.1em] text-muted-foreground uppercase">
				{monster.status === "KNOCKED_DOWN" ? "Knocked down" : "Available"}
				{monster.inTeam ? ` / Team slot ${monster.teamSlotPosition}` : ""}
			</p>
			<div className="mt-5">
				<div className="flex justify-between text-[0.5625rem] uppercase">
					<span className="text-muted-foreground">Health</span>
					<span>
						{monster.currentHp} / {monster.maxHp} HP
					</span>
				</div>
				<div
					className="mt-2 h-1 bg-muted"
					role="progressbar"
					aria-label={`${monster.speciesName} health`}
					aria-valuemin={0}
					aria-valuemax={monster.maxHp}
					aria-valuenow={monster.currentHp}
				>
					<div
						className="h-full bg-foreground"
						style={{ width: `${healthPercent}%` }}
					/>
				</div>
			</div>
		</li>
	);
}

function TeamSummary({ team }: { team: CurrentTeam }) {
	return (
		<div>
			<p
				className={`flex items-center gap-2 text-[0.625rem] tracking-[0.12em] uppercase ${team.valid ? "text-success" : "text-destructive"}`}
			>
				<ShieldCheck aria-hidden="true" className="size-4" />
				{team.valid ? "Valid for an encounter" : "Team needs attention"}
			</p>
			<ol className="mt-5 border-t">
				{[1, 2, 3].map((position) => {
					const slot = team.slots.find(
						(candidate) => candidate.slotPosition === position,
					);
					return (
						<li
							key={position}
							className="flex min-h-20 items-center gap-4 border-b py-3"
						>
							<span className="text-[0.5625rem] text-muted-foreground">
								{String(position).padStart(2, "0")}
							</span>
							{slot ? (
								<>
									<img
										src={slot.monster.imageUrl}
										alt=""
										className="size-14 object-contain"
									/>
									<div>
										<p className="text-xs font-semibold uppercase">
											{slot.monster.speciesName}
										</p>
										<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
											Level {slot.monster.level} / {slot.monster.currentHp} HP
										</p>
									</div>
								</>
							) : (
								<span className="text-xs text-muted-foreground">
									Empty slot
								</span>
							)}
						</li>
					);
				})}
			</ol>
			{team.validationErrors.length > 0 && (
				<ul className="mt-5 space-y-2 text-xs leading-5 text-destructive">
					{team.validationErrors.map((error) => (
						<li key={error}>
							{teamValidationMessages[error] ??
								"Review the current team before an encounter."}
						</li>
					))}
				</ul>
			)}
			{team.slots.length === 0 && (
				<p className="mt-5 text-xs leading-6 text-muted-foreground">
					No active team has been saved yet.
				</p>
			)}
		</div>
	);
}
