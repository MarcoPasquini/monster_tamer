import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { HeartPulse } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { getHealingErrorMessage } from "@/features/economy/adapter/inbound/react/economy-error-message";
import {
	potionOptionsQueryOptions,
	walletQueryOptions,
} from "@/features/economy/adapter/inbound/react/economy-queries";
import { economyGateway } from "@/features/economy/config/economy";
import {
	createHealPurchase,
	getPotionPurchaseBlock,
	type HealPurchase,
} from "@/features/economy/domain/model/healing";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

interface HealingPanelProps {
	monster: {
		id: string;
		currentHp: number;
		maxHp: number;
	};
}

export function HealingPanel({ monster }: HealingPanelProps) {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const potionsQuery = useQuery(potionOptionsQueryOptions(useCases));
	const walletQuery = useQuery(walletQueryOptions(useCases));
	const healMutation = useMutation({
		mutationFn: async (purchase: HealPurchase) =>
			economyGateway.healOwnedMonster({
				accessToken: await requireAccessToken(useCases),
				purchase,
			}),
		onSuccess: async (result) => {
			queryClient.setQueryData(gameQueryKeys.wallet, {
				balanceCoins: result.walletBalanceCoins,
			});
			await refreshAffectedState();
		},
		onError: async (error) => {
			if (
				error instanceof ApiError &&
				["PURCHASE_OUTCOME_PENDING", "NETWORK_ERROR"].includes(error.code)
			) {
				await refreshAffectedState();
			}
		},
	});
	const currentHp =
		healMutation.data?.ownedMonsterId === monster.id
			? healMutation.data.currentHp
			: monster.currentHp;
	const walletBalance =
		healMutation.data?.walletBalanceCoins ?? walletQuery.data?.balanceCoins;

	async function refreshAffectedState() {
		await Promise.all([
			queryClient.invalidateQueries({
				queryKey: gameQueryKeys.ownedMonster(monster.id),
			}),
			queryClient.invalidateQueries({ queryKey: gameQueryKeys.roster }),
			queryClient.invalidateQueries({ queryKey: gameQueryKeys.currentTeam }),
			queryClient.invalidateQueries({ queryKey: gameQueryKeys.wallet }),
		]);
	}

	return (
		<section className="mt-9" aria-labelledby="healing-title">
			<div className="border-b pb-3">
				<h3
					id="healing-title"
					className="flex items-center gap-2 text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
				>
					<HeartPulse className="size-4" aria-hidden="true" />
					Potion healing
				</h3>
				<p className="mt-3 text-[0.6875rem] leading-5 text-muted-foreground">
					Purchase and apply a potion immediately. Healing also restores a
					knocked-down monster to an available state.
				</p>
			</div>
			<div className="mt-5">
				{potionsQuery.isPending ? (
					<p className="text-xs text-muted-foreground" role="status">
						Loading potion options…
					</p>
				) : potionsQuery.isError ? (
					<SectionError
						title="Potion prices are unavailable."
						isRetrying={potionsQuery.isFetching}
						onRetry={() => void potionsQuery.refetch()}
					/>
				) : (
					<div className="grid gap-px border bg-border">
						{potionsQuery.data.map((potion) => {
							const blockReason = getPotionPurchaseBlock(
								currentHp,
								monster.maxHp,
								potion.priceCoins,
								walletBalance,
							);
							return (
								<div key={potion.tier} className="bg-background p-4">
									<div className="flex items-center justify-between gap-4 text-xs uppercase">
										<strong>{potion.tier}</strong>
										<span>+{potion.healAmountHp} HP</span>
									</div>
									<Button
										variant="outline"
										size="sm"
										className="mt-3 w-full"
										disabled={blockReason !== null || healMutation.isPending}
										onClick={() =>
											healMutation.mutate(
												createHealPurchase(monster.id, potion.tier),
											)
										}
									>
										{healMutation.isPending &&
										healMutation.variables?.potionTier === potion.tier
											? "Applying potion…"
											: (blockReason ?? `Heal for ${potion.priceCoins} coins`)}
									</Button>
								</div>
							);
						})}
					</div>
				)}
				{walletQuery.isError && (
					<div className="mt-4">
						<SectionError
							title="The current coin balance is unavailable."
							isRetrying={walletQuery.isFetching}
							onRetry={() => void walletQuery.refetch()}
						/>
					</div>
				)}
				{healMutation.isSuccess && (
					<p
						className="mt-4 border-l-2 border-success pl-4 text-xs leading-6 text-success"
						role="status"
					>
						Restored {healMutation.data.healedAmountHp} HP for{" "}
						{healMutation.data.coinsSpent} coins. Current health:{" "}
						{healMutation.data.currentHp} / {healMutation.data.maxHp} HP.
						Wallet: {healMutation.data.walletBalanceCoins} coins.
					</p>
				)}
				{healMutation.isError && (
					<div className="mt-4" role="alert">
						<p className="text-xs leading-6 text-destructive">
							{getHealingErrorMessage(healMutation.error)}
						</p>
						{healMutation.error instanceof ApiError &&
							["PURCHASE_OUTCOME_PENDING", "NETWORK_ERROR"].includes(
								healMutation.error.code,
							) &&
							healMutation.variables && (
								<Button
									variant="outline"
									size="sm"
									className="mt-3"
									disabled={healMutation.isPending}
									onClick={() => healMutation.mutate(healMutation.variables)}
								>
									Resume same purchase
								</Button>
							)}
					</div>
				)}
			</div>
		</section>
	);
}
