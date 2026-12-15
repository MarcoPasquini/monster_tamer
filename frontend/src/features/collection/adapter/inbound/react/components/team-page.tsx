import { useQuery } from "@tanstack/react-query";
import { Link, Navigate } from "@tanstack/react-router";
import { ArrowLeft, RotateCcw } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	currentTeamQueryOptions,
	rosterQueryOptions,
} from "@/features/collection/adapter/inbound/react/collection-queries";
import { playerProfileQueryOptions } from "@/features/player/adapter/inbound/react/player-queries";
import { TeamEditor } from "./team-editor";

export function TeamPage() {
	const { useCases } = useAuth();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));
	const initialized = profileQuery.data?.initialized ?? false;
	const rosterQuery = useQuery(rosterQueryOptions(useCases, initialized));
	const teamQuery = useQuery(currentTeamQueryOptions(useCases, initialized));

	if (profileQuery.isPending) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]" role="status">
					Loading your team…
				</h1>
			</main>
		);
	}

	if (profileQuery.isError) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]">Team unavailable</h1>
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
			<section className="border-x border-b px-5 py-10 sm:px-8 sm:py-12 lg:px-10">
				<Link
					to="/collection"
					className="inline-flex items-center gap-2 text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring"
				>
					<ArrowLeft className="size-3.5" aria-hidden="true" />
					Collection
				</Link>
				<p className="mt-8 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
					Preparation / Active formation
				</p>
				<h1 className="mt-6 text-[clamp(3rem,6vw,6rem)] leading-[0.9] font-medium tracking-[-0.075em] uppercase">
					Current
					<br />
					<span className="text-muted-foreground">Team.</span>
				</h1>
				<p className="mt-6 max-w-xl text-xs leading-6 text-muted-foreground">
					Arrange one to three living monsters. Slot order is preserved for the
					next encounter, and changes apply only when you save.
				</p>
			</section>

			{rosterQuery.isPending || teamQuery.isPending ? (
				<p
					className="border-x border-b px-5 py-16 text-center text-xs text-muted-foreground"
					role="status"
				>
					Loading the roster and saved formation…
				</p>
			) : rosterQuery.isError || teamQuery.isError ? (
				<div className="border-x border-b px-5 py-8 sm:px-8 lg:px-10">
					<SectionError
						title="The team editor could not load both the roster and saved team."
						isRetrying={rosterQuery.isFetching || teamQuery.isFetching}
						onRetry={() => {
							void rosterQuery.refetch();
							void teamQuery.refetch();
						}}
					/>
				</div>
			) : (
				<TeamEditor
					team={teamQuery.data}
					monsters={rosterQuery.data.monsters}
				/>
			)}
		</main>
	);
}
