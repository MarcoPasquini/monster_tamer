import {
	type UseMutationResult,
	useMutation,
	useQuery,
	useQueryClient,
} from "@tanstack/react-query";
import { CalendarDays, Check, Coins } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { getDailyBonusErrorMessage } from "@/features/economy/adapter/inbound/react/economy-error-message";
import { dailyBonusStatusQueryOptions } from "@/features/economy/adapter/inbound/react/economy-queries";
import { economyGateway } from "@/features/economy/config/economy";
import {
	applyDailyBonusClaim,
	type ClaimDailyBonusResult,
	createDailyBonusClaim,
	type DailyBonusClaim,
	type DailyBonusStatus,
	formatGameDate,
} from "@/features/economy/domain/model/daily-bonus";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function DailyBonusPanel() {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const statusQuery = useQuery(dailyBonusStatusQueryOptions(useCases));
	const claimMutation = useMutation({
		mutationFn: async (claim: DailyBonusClaim) =>
			economyGateway.claimDailyBonus({
				accessToken: await requireAccessToken(useCases),
				claim,
			}),
		onSuccess: async (result) => {
			queryClient.setQueryData<DailyBonusStatus | undefined>(
				gameQueryKeys.dailyBonus,
				(current) =>
					current ? applyDailyBonusClaim(current, result) : current,
			);
			queryClient.setQueryData(gameQueryKeys.wallet, {
				balanceCoins: result.walletBalanceCoins,
			});
			await Promise.all([
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.dailyBonus }),
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.wallet }),
			]);
		},
	});

	return (
		<section
			className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
			aria-labelledby="daily-bonus-title"
		>
			<div className="flex items-start justify-between gap-5 border-b pb-5">
				<div>
					<p className="flex items-center gap-2 text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
						<CalendarDays className="size-3.5" aria-hidden="true" />
						Game calendar / UTC
					</p>
					<h2
						id="daily-bonus-title"
						className="mt-2 text-2xl tracking-[-0.05em] uppercase"
					>
						Daily supply
					</h2>
				</div>
				{statusQuery.data && (
					<p className="text-right text-[0.5625rem] text-muted-foreground uppercase">
						<time dateTime={statusQuery.data.gameDate}>
							{formatGameDate(statusQuery.data.gameDate)}
						</time>
					</p>
				)}
			</div>

			{statusQuery.isPending ? (
				<p className="py-10 text-xs text-muted-foreground" role="status">
					Loading today’s bonus and claim calendar…
				</p>
			) : statusQuery.isError ? (
				<div className="pt-6">
					<SectionError
						title="The daily-bonus calendar is unavailable."
						isRetrying={statusQuery.isFetching}
						onRetry={() => void statusQuery.refetch()}
					/>
				</div>
			) : (
				<DailyBonusContent
					status={statusQuery.data}
					isClaimed={
						statusQuery.data.claimedToday ||
						claimMutation.data?.gameDate === statusQuery.data.gameDate
					}
					claimMutation={claimMutation}
				/>
			)}
		</section>
	);
}

interface DailyBonusContentProps {
	status: DailyBonusStatus;
	isClaimed: boolean;
	claimMutation: UseMutationResult<
		ClaimDailyBonusResult,
		Error,
		DailyBonusClaim,
		unknown
	>;
}

function DailyBonusContent({
	status,
	isClaimed,
	claimMutation,
}: DailyBonusContentProps) {
	return (
		<div className="grid gap-8 pt-6 lg:grid-cols-[1fr_1fr_1.2fr]">
			<div>
				<p className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
					{status.claimedToday ? "Claimed today" : "Available today"}
				</p>
				<p className="mt-3 flex items-center gap-3 text-4xl font-medium tracking-[-0.06em]">
					<Coins className="size-6 text-muted-foreground" aria-hidden="true" />
					{status.todayRewardCoins}
					<span className="text-xs tracking-normal text-muted-foreground uppercase">
						coins
					</span>
				</p>
				<p className="mt-3 text-xs leading-5 text-muted-foreground">
					Day {status.streakDaysIfClaimedToday} streak · Next reward{" "}
					{status.nextDayRewardCoins} coins on{" "}
					{formatGameDate(status.nextGameDate)}
				</p>
			</div>
			<div>
				<Button
					disabled={isClaimed || claimMutation.isPending}
					onClick={() => claimMutation.mutate(createDailyBonusClaim())}
				>
					{claimMutation.isPending
						? "Claiming daily bonus…"
						: isClaimed
							? "Daily bonus claimed"
							: "Claim daily bonus"}
				</Button>
				{claimMutation.isSuccess && (
					<p
						className="mt-4 flex items-center gap-2 text-xs text-success"
						role="status"
					>
						<Check className="size-4" aria-hidden="true" />
						{claimMutation.data.coinsGranted} coins received. Balance{" "}
						{claimMutation.data.walletBalanceCoins}.
					</p>
				)}
				{claimMutation.isError && (
					<div className="mt-4" role="alert">
						<p className="text-xs leading-5 text-destructive">
							{getDailyBonusErrorMessage(claimMutation.error)}
						</p>
						{claimMutation.variables && (
							<Button
								variant="outline"
								size="sm"
								className="mt-3"
								disabled={claimMutation.isPending}
								onClick={() => claimMutation.mutate(claimMutation.variables)}
							>
								Retry same claim
							</Button>
						)}
					</div>
				)}
			</div>
			<div>
				<p className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
					Claimed this month / {status.claimedDatesThisMonth.length}
				</p>
				{status.claimedDatesThisMonth.length === 0 ? (
					<p className="mt-3 text-xs leading-5 text-muted-foreground">
						No claims recorded this month.
					</p>
				) : (
					<ul
						className="mt-3 flex flex-wrap gap-2"
						aria-label="Claimed game dates"
					>
						{status.claimedDatesThisMonth.map((date) => (
							<li
								key={date}
								className="border px-2 py-1 text-[0.5625rem] text-muted-foreground uppercase"
							>
								<time dateTime={date}>{formatGameDate(date)}</time>
							</li>
						))}
					</ul>
				)}
			</div>
		</div>
	);
}
