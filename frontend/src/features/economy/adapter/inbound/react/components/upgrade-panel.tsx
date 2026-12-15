import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { TrendingUp } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	getUpgradeErrorMessage,
	isUpgradePurchaseResumable,
} from "@/features/economy/adapter/inbound/react/economy-error-message";
import {
	purchaseAffectedQueryKeys,
	upgradeQuoteQueryOptions,
	walletQueryOptions,
} from "@/features/economy/adapter/inbound/react/economy-queries";
import { economyGateway } from "@/features/economy/config/economy";
import {
	createUpgradePurchase,
	getUpgradePurchaseBlock,
	type UpgradePurchase,
} from "@/features/economy/domain/model/upgrade";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

interface UpgradePanelProps {
	monster: {
		id: string;
		currentHp: number;
	};
}

export function UpgradePanel({ monster }: UpgradePanelProps) {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const quoteQuery = useQuery(upgradeQuoteQueryOptions(useCases, monster.id));
	const walletQuery = useQuery(walletQueryOptions(useCases));
	const upgradeMutation = useMutation({
		mutationFn: async (purchase: UpgradePurchase) =>
			economyGateway.upgradeOwnedMonster({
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
				["UPGRADE_QUOTE_EXPIRED", "MONSTER_LEVEL_CONFLICT"].includes(error.code)
			) {
				await queryClient.resetQueries({
					queryKey: gameQueryKeys.upgradeQuote(monster.id),
				});
			} else if (isUpgradePurchaseResumable(error)) {
				await refreshAffectedState();
			}
		},
	});
	const quote = quoteQuery.data;
	const walletBalance =
		upgradeMutation.data?.walletBalanceCoins ?? walletQuery.data?.balanceCoins;
	const blockReason = quote
		? getUpgradePurchaseBlock(
				monster.currentHp,
				quote.priceCoins,
				walletBalance,
			)
		: null;

	async function refreshAffectedState() {
		await Promise.all(
			purchaseAffectedQueryKeys(monster.id).map((queryKey) =>
				queryClient.invalidateQueries({ queryKey }),
			),
		);
	}

	return (
		<section className="mt-9" aria-labelledby="upgrade-title">
			<div className="border-b pb-3">
				<h3
					id="upgrade-title"
					className="flex items-center gap-2 text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
				>
					<TrendingUp className="size-4" aria-hidden="true" />
					Level upgrade
				</h3>
				<p className="mt-3 text-[0.6875rem] leading-5 text-muted-foreground">
					Purchase one authoritative level increase. The next price is confirmed
					before any coins are spent.
				</p>
			</div>
			<div className="mt-5">
				{quoteQuery.isPending ? (
					<p className="text-xs text-muted-foreground" role="status">
						Loading the current upgrade quote…
					</p>
				) : quoteQuery.isError ? (
					<SectionError
						title={getUpgradeErrorMessage(quoteQuery.error)}
						isRetrying={quoteQuery.isFetching}
						onRetry={() => void quoteQuery.refetch()}
					/>
				) : quote ? (
					<div className="border p-4">
						<dl className="grid grid-cols-2 gap-4 text-xs uppercase">
							<div>
								<dt className="text-muted-foreground">Current level</dt>
								<dd className="mt-2 text-2xl">{quote.currentLevel}</dd>
							</div>
							<div>
								<dt className="text-muted-foreground">Upgrade price</dt>
								<dd className="mt-2 text-2xl">{quote.priceCoins}</dd>
							</div>
						</dl>
						<p className="mt-4 text-[0.625rem] text-muted-foreground uppercase">
							Available balance: {walletBalance ?? "Loading…"}
							{walletBalance === undefined ? "" : " coins"}
						</p>
						<Button
							className="mt-4 w-full"
							disabled={blockReason !== null || upgradeMutation.isPending}
							onClick={() =>
								upgradeMutation.mutate(createUpgradePurchase(quote))
							}
						>
							{upgradeMutation.isPending
								? "Purchasing upgrade…"
								: (blockReason ??
									`Upgrade to level ${quote.currentLevel + 1} for ${quote.priceCoins} coins`)}
						</Button>
					</div>
				) : null}
				{walletQuery.isError && (
					<div className="mt-4">
						<SectionError
							title="The current coin balance is unavailable."
							isRetrying={walletQuery.isFetching}
							onRetry={() => void walletQuery.refetch()}
						/>
					</div>
				)}
				{upgradeMutation.isSuccess && (
					<p
						className="mt-4 border-l-2 border-success pl-4 text-xs leading-6 text-success"
						role="status"
					>
						Level {upgradeMutation.data.newLevel} reached for{" "}
						{upgradeMutation.data.coinsSpent} coins. Remaining balance:{" "}
						{upgradeMutation.data.walletBalanceCoins} coins.
					</p>
				)}
				{upgradeMutation.isError && (
					<div className="mt-4" role="alert">
						<p className="text-xs leading-6 text-destructive">
							{getUpgradeErrorMessage(upgradeMutation.error)}
						</p>
						{isUpgradePurchaseResumable(upgradeMutation.error) &&
							upgradeMutation.variables && (
								<Button
									variant="outline"
									size="sm"
									className="mt-3"
									disabled={upgradeMutation.isPending}
									onClick={() =>
										upgradeMutation.mutate(upgradeMutation.variables)
									}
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
