import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, Navigate, useNavigate } from "@tanstack/react-router";
import {
	ArrowUpRight,
	LockKeyhole,
	RotateCcw,
	ShieldCheck,
} from "lucide-react";
import { useEffect, useRef } from "react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { currentTeamQueryOptions } from "@/features/collection/adapter/inbound/react/collection-queries";
import { getTeamValidationMessage } from "@/features/collection/domain/model/team-draft";
import {
	getEncounterErrorMessage,
	isSettlementInProgressConflict,
	shouldRefreshPreview,
} from "@/features/encounter/adapter/inbound/react/encounter-error-message";
import { activeEncounterQueryOptions } from "@/features/encounter/adapter/inbound/react/encounter-queries";
import { encounterGateway } from "@/features/encounter/config/encounter";
import {
	createGenerateOptionsCommand,
	createStartEncounterCommand,
	type GenerateOptionsCommand,
	type StartEncounterCommand,
} from "@/features/encounter/domain/model/encounter";
import { playerProfileQueryOptions } from "@/features/player/adapter/inbound/react/player-queries";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function EncounterPreviewPage() {
	const { useCases } = useAuth();
	const navigate = useNavigate();
	const queryClient = useQueryClient();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));
	const initialized = profileQuery.data?.initialized ?? false;
	const teamQuery = useQuery(currentTeamQueryOptions(useCases, initialized));
	const activeQuery = useQuery(
		activeEncounterQueryOptions(useCases, initialized),
	);
	const requestedTeamVersion = useRef<number | null>(null);
	const settlementRetryCount = useRef(0);
	const team = teamQuery.data;
	const activeEncounter = activeQuery.data?.encounter;

	const generateMutation = useMutation({
		mutationFn: async (command: GenerateOptionsCommand) =>
			encounterGateway.generateOptions({
				accessToken: await requireAccessToken(useCases),
				command,
			}),
		onSuccess: () => {
			settlementRetryCount.current = 0;
		},
	});
	const startMutation = useMutation({
		mutationFn: async (command: StartEncounterCommand) =>
			encounterGateway.startEncounter({
				accessToken: await requireAccessToken(useCases),
				command,
			}),
		onSuccess: async (encounter) => {
			queryClient.setQueryData(
				gameQueryKeys.encounter(encounter.encounterId),
				encounter,
			);
			queryClient.setQueryData(gameQueryKeys.activeEncounter, {
				active: true,
				encounter,
			});
			await navigate({
				to: "/encounters/$encounterId",
				params: { encounterId: encounter.encounterId },
			});
		},
		onError: async (error) => {
			if (
				error instanceof ApiError &&
				error.code === "ACTIVE_ENCOUNTER_EXISTS"
			) {
				await queryClient.invalidateQueries({
					queryKey: gameQueryKeys.activeEncounter,
				});
			} else if (isSettlementInProgressConflict(error)) {
				await Promise.all([
					queryClient.invalidateQueries({ queryKey: gameQueryKeys.roster }),
					queryClient.invalidateQueries({
						queryKey: gameQueryKeys.currentTeam,
					}),
					queryClient.invalidateQueries({ queryKey: gameQueryKeys.wallet }),
				]);
			}
		},
	});

	const waitingForPreviousSettlement =
		!generateMutation.data &&
		generateMutation.isError &&
		isSettlementInProgressConflict(generateMutation.error) &&
		settlementRetryCount.current < 10;

	useEffect(() => {
		if (!waitingForPreviousSettlement) {
			return;
		}
		const timer = setTimeout(() => {
			settlementRetryCount.current += 1;
			void Promise.all([
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.roster }),
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.currentTeam }),
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.wallet }),
			]);
			generateMutation.mutate(createGenerateOptionsCommand());
		}, 1_000);
		return () => clearTimeout(timer);
	}, [generateMutation.mutate, queryClient, waitingForPreviousSettlement]);

	useEffect(() => {
		if (
			!initialized ||
			!team?.valid ||
			activeQuery.data?.active !== false ||
			requestedTeamVersion.current === team.version
		) {
			return;
		}
		requestedTeamVersion.current = team.version;
		generateMutation.mutate(createGenerateOptionsCommand());
	}, [activeQuery.data?.active, generateMutation.mutate, initialized, team]);

	if (profileQuery.isPending) {
		return <EncounterLoading label="Restoring your expedition…" />;
	}
	if (profileQuery.isError) {
		return (
			<EncounterUnavailable
				title="Your player profile could not be loaded."
				isRetrying={profileQuery.isFetching}
				onRetry={() => void profileQuery.refetch()}
			/>
		);
	}
	if (!profileQuery.data.initialized) {
		return <Navigate to="/onboarding" replace />;
	}
	if (teamQuery.isPending || activeQuery.isPending) {
		return <EncounterLoading label="Checking your team and saved battle…" />;
	}
	if (activeEncounter) {
		return (
			<Navigate
				to="/encounters/$encounterId"
				params={{ encounterId: activeEncounter.encounterId }}
				replace
			/>
		);
	}
	if (teamQuery.isError || activeQuery.isError) {
		return (
			<EncounterUnavailable
				title="Your preparation state could not be loaded."
				isRetrying={teamQuery.isFetching || activeQuery.isFetching}
				onRetry={() => {
					void teamQuery.refetch();
					void activeQuery.refetch();
				}}
			/>
		);
	}

	if (!team) {
		return <EncounterLoading label="Restoring the current formation…" />;
	}

	const preview = generateMutation.data;
	const opponent = preview?.options[0];

	function refreshPreview() {
		if (!team) {
			return;
		}
		startMutation.reset();
		requestedTeamVersion.current = team.version;
		generateMutation.mutate(createGenerateOptionsCommand());
	}

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="border-x border-b px-5 py-10 sm:px-8 sm:py-12 lg:px-10">
				<Link
					to="/"
					className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring"
				>
					← Base camp
				</Link>
				<p className="mt-8 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
					Preparation / Wild signal acquired
				</p>
				<h1 className="mt-6 text-[clamp(3rem,6vw,6rem)] leading-[0.9] font-medium tracking-[-0.075em] uppercase">
					Encounter
					<br />
					<span className="text-muted-foreground">Preview.</span>
				</h1>
			</section>

			{!team.valid ? (
				<section className="border-x border-b px-5 py-10 sm:px-8 lg:px-10">
					<h2 className="text-2xl font-medium tracking-[-0.04em] uppercase">
						Team needs attention
					</h2>
					<ul
						className="mt-5 space-y-2 text-xs leading-5 text-destructive"
						role="alert"
					>
						{(team.validationErrors.length > 0
							? team.validationErrors
							: ["TEAM_EMPTY"]
						).map((error) => (
							<li key={error}>{getTeamValidationMessage(error)}</li>
						))}
					</ul>
					<div className="mt-6 flex flex-wrap gap-3">
						<Button render={<Link to="/team" />}>Edit current team</Button>
						<Button variant="outline" render={<Link to="/collection" />}>
							Heal or review monsters
						</Button>
					</div>
				</section>
			) : waitingForPreviousSettlement ? (
				<p
					className="border-x border-b px-5 py-16 text-center text-xs text-muted-foreground"
					role="status"
				>
					Finalizing your previous encounter’s HP and collection changes…
				</p>
			) : generateMutation.isError && !preview ? (
				<section className="border-x border-b px-5 py-8 sm:px-8 lg:px-10">
					<p className="text-xs leading-6 text-destructive" role="alert">
						{getEncounterErrorMessage(generateMutation.error)}
					</p>
					{generateMutation.variables && (
						<Button
							variant="outline"
							className="mt-5"
							disabled={generateMutation.isPending}
							onClick={() =>
								generateMutation.mutate(generateMutation.variables)
							}
						>
							<RotateCcw aria-hidden="true" />
							Retry same preview request
						</Button>
					)}
				</section>
			) : !preview || !opponent ? (
				<p
					className="border-x border-b px-5 py-16 text-center text-xs text-muted-foreground"
					role="status"
				>
					Locking one wild opponent to your current team…
				</p>
			) : (
				<>
					<section className="grid border-x border-b lg:grid-cols-[1.2fr_1fr]">
						<div className="px-5 py-8 sm:px-8 lg:px-10">
							<div className="flex items-start justify-between gap-4 border-b pb-5">
								<div>
									<p className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase">
										{opponent.elementType} / Level {opponent.level}
									</p>
									<h2 className="mt-2 text-4xl font-medium tracking-[-0.06em] uppercase">
										{opponent.speciesName}
									</h2>
								</div>
								<span className="border px-3 py-2 text-[0.5625rem] tracking-[0.12em] uppercase">
									Threat +{opponent.threshold}
								</span>
							</div>
							<img
								src={opponent.imageUrl}
								alt={`${opponent.speciesName}, wild opponent`}
								className="mx-auto my-8 size-52 object-contain sm:size-64"
							/>
							<p className="text-xs leading-6 text-muted-foreground">
								{opponent.description}
							</p>
							<dl className="mt-7 grid grid-cols-3 gap-px border bg-border">
								<PreviewStat label="Max HP" value={opponent.maxHp} />
								<PreviewStat label="Attack" value={opponent.attack} />
								<PreviewStat label="Speed" value={opponent.speed} />
							</dl>
						</div>
						<div className="border-t px-5 py-8 sm:px-8 lg:border-t-0 lg:border-l lg:px-10">
							<p className="flex items-center gap-2 text-[0.625rem] tracking-[0.13em] text-success uppercase">
								<LockKeyhole className="size-4" aria-hidden="true" />
								Species and threat locked
							</p>
							<p className="mt-4 text-xs leading-6 text-muted-foreground">
								Refreshing or revisiting this screen cannot reroll the species
								or difficulty. Team harmonic level: {preview.teamHarmonicLevel}.
							</p>
							<h3 className="mt-8 text-[0.625rem] tracking-[0.13em] uppercase">
								Opponent abilities
							</h3>
							<ul className="mt-4 divide-y border-y">
								{opponent.abilities.map((ability) => (
									<li key={ability.id} className="py-4">
										<p className="text-xs font-semibold uppercase">
											{ability.name}
										</p>
										<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
											{ability.type} / Power {ability.power} / Accuracy{" "}
											{ability.accuracy}%
										</p>
										<p className="mt-2 text-xs leading-5 text-muted-foreground">
											{ability.description}
										</p>
									</li>
								))}
							</ul>
						</div>
					</section>

					<section className="border-x border-b px-5 py-7 sm:px-8 lg:px-10">
						<h2 className="flex items-center gap-2 text-[0.625rem] tracking-[0.13em] uppercase">
							<ShieldCheck className="size-4" aria-hidden="true" />
							Current formation / Valid
						</h2>
						<ol className="mt-4 grid gap-px border bg-border sm:grid-cols-3">
							{team.slots.map((slot) => (
								<li
									key={slot.monster.id}
									className="flex items-center gap-3 bg-background p-4"
								>
									<img
										src={slot.monster.imageUrl}
										alt=""
										className="size-12 object-contain"
									/>
									<div>
										<p className="text-xs font-semibold uppercase">
											{slot.monster.speciesName}
										</p>
										<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
											Level {slot.monster.level} / {slot.monster.currentHp} HP
										</p>
									</div>
								</li>
							))}
						</ol>
						{startMutation.isError && (
							<div className="mt-5" role="alert">
								<p className="text-xs leading-5 text-destructive">
									{getEncounterErrorMessage(startMutation.error)}
								</p>
								{shouldRefreshPreview(startMutation.error) ? (
									<Button
										variant="outline"
										size="sm"
										className="mt-3"
										onClick={refreshPreview}
									>
										Refresh locked opponent
									</Button>
								) : startMutation.variables ? (
									<Button
										variant="outline"
										size="sm"
										className="mt-3"
										disabled={startMutation.isPending}
										onClick={() =>
											startMutation.mutate(startMutation.variables)
										}
									>
										Retry same start
									</Button>
								) : null}
							</div>
						)}
						<Button
							size="lg"
							className="mt-6"
							disabled={startMutation.isPending || generateMutation.isPending}
							onClick={() =>
								startMutation.mutate(
									createStartEncounterCommand(
										preview.optionGenerationId,
										opponent.speciesId,
									),
								)
							}
						>
							{startMutation.isPending ? "Starting battle…" : "Start encounter"}
							<ArrowUpRight aria-hidden="true" />
						</Button>
					</section>
				</>
			)}
		</main>
	);
}

function PreviewStat({ label, value }: { label: string; value: number }) {
	return (
		<div className="bg-background p-4 text-center">
			<dt className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
				{label}
			</dt>
			<dd className="mt-2 text-2xl">{value}</dd>
		</div>
	);
}

function EncounterLoading({ label }: { label: string }) {
	return (
		<main className="px-5 py-16 sm:px-10">
			<h1 className="text-3xl tracking-[-0.05em]" role="status">
				{label}
			</h1>
		</main>
	);
}

function EncounterUnavailable({
	title,
	isRetrying,
	onRetry,
}: {
	title: string;
	isRetrying: boolean;
	onRetry: () => void;
}) {
	return (
		<main className="px-5 py-16 sm:px-10">
			<h1 className="text-3xl tracking-[-0.05em]">Encounter unavailable</h1>
			<SectionError title={title} isRetrying={isRetrying} onRetry={onRetry} />
		</main>
	);
}
