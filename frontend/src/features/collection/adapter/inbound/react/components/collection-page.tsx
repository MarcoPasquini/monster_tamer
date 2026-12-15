import { useQuery } from "@tanstack/react-query";
import { Navigate } from "@tanstack/react-router";
import { RotateCcw } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	ownedMonsterQueryOptions,
	rosterQueryOptions,
} from "@/features/collection/adapter/inbound/react/collection-queries";
import { playerProfileQueryOptions } from "@/features/player/adapter/inbound/react/player-queries";
import { OwnedMonsterCard } from "./owned-monster-card";
import { OwnedMonsterDetails } from "./owned-monster-details";

interface CollectionPageProps {
	selectedMonsterId: string | null;
	onSelect: (monsterId: string) => void;
	onClose: () => void;
}

export function CollectionPage({
	selectedMonsterId,
	onSelect,
	onClose,
}: CollectionPageProps) {
	const { useCases } = useAuth();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));
	const initialized = profileQuery.data?.initialized ?? false;
	const rosterQuery = useQuery(rosterQueryOptions(useCases, initialized));
	const detailsQuery = useQuery(
		ownedMonsterQueryOptions(
			useCases,
			selectedMonsterId ?? "",
			initialized && selectedMonsterId !== null,
		),
	);

	if (profileQuery.isPending) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]" role="status">
					Loading your collection…
				</h1>
			</main>
		);
	}

	if (profileQuery.isError) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]">Collection unavailable</h1>
				<Button
					variant="outline"
					className="mt-6"
					disabled={profileQuery.isFetching}
					onClick={() => void profileQuery.refetch()}
				>
					<RotateCcw aria-hidden="true" />
					Retry player profile
				</Button>
			</main>
		);
	}

	if (!profileQuery.data.initialized) {
		return <Navigate to="/onboarding" replace />;
	}

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="grid border-x border-b lg:grid-cols-[1fr_18rem]">
				<div className="px-5 py-10 sm:px-8 sm:py-12 lg:px-10 lg:py-14">
					<p className="flex items-center gap-2 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
						<span className="size-1.5 bg-success" aria-hidden="true" />
						Persistent collection / Owned specimens
					</p>
					<h1 className="mt-7 text-[clamp(3rem,7vw,6.5rem)] leading-[0.88] font-medium tracking-[-0.075em] uppercase">
						Your
						<br />
						<span className="text-muted-foreground">Collection.</span>
					</h1>
					<p className="mt-7 max-w-lg text-xs leading-6 text-muted-foreground">
						Review current health, scaled attributes, abilities, and encounter
						availability for every monster you own.
					</p>
				</div>
				<div className="flex items-end justify-between border-t px-5 py-6 sm:px-8 lg:flex-col lg:items-start lg:justify-between lg:border-t-0 lg:border-l lg:px-8 lg:py-10">
					<div>
						<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
							Owned monsters
						</p>
						<p className="mt-2 text-4xl font-medium tracking-[-0.06em]">
							{rosterQuery.data
								? String(rosterQuery.data.totalCount).padStart(2, "0")
								: "––"}
						</p>
					</div>
					<p className="text-right text-[0.5rem] leading-5 tracking-[0.12em] text-muted-foreground uppercase lg:text-left">
						Select a monster
						<br />
						to open its current record
					</p>
				</div>
			</section>

			<section
				className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
				aria-label="Owned monster list"
			>
				{rosterQuery.isPending ? (
					<p
						className="py-16 text-center text-xs text-muted-foreground"
						role="status"
					>
						Loading your saved monsters…
					</p>
				) : rosterQuery.isError ? (
					<SectionError
						title="Your collection could not be loaded. No empty roster has been assumed."
						isRetrying={rosterQuery.isFetching}
						onRetry={() => void rosterQuery.refetch()}
					/>
				) : rosterQuery.data.monsters.length === 0 ? (
					<div className="py-16 text-center">
						<h2 className="text-2xl tracking-[-0.05em]">
							No monsters in your collection.
						</h2>
						<p className="mt-3 text-xs text-muted-foreground">
							Win an encounter to add a defeated opponent to your collection.
						</p>
					</div>
				) : (
					<ol className="grid gap-px border bg-border sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
						{rosterQuery.data.monsters.map((monster) => (
							<OwnedMonsterCard
								key={monster.id}
								monster={monster}
								onSelect={(selected) => onSelect(selected.id)}
							/>
						))}
					</ol>
				)}
			</section>

			<OwnedMonsterDetails
				monster={detailsQuery.data}
				open={selectedMonsterId !== null}
				isLoading={detailsQuery.isPending && selectedMonsterId !== null}
				isError={detailsQuery.isError}
				isRetrying={detailsQuery.isFetching}
				onRetry={() => void detailsQuery.refetch()}
				onOpenChange={(open) => {
					if (!open) {
						onClose();
					}
				}}
			/>
		</main>
	);
}
