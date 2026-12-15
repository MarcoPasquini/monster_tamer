import { useQuery } from "@tanstack/react-query";
import { createFileRoute } from "@tanstack/react-router";
import { RotateCcw } from "lucide-react";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { catalogSpeciesQueryOptions } from "@/features/catalog/adapter/inbound/react/catalog-queries";
import { SpeciesCard } from "@/features/catalog/adapter/inbound/react/components/species-card";
import { SpeciesDetails } from "@/features/catalog/adapter/inbound/react/components/species-details";
import type { Species } from "@/features/catalog/domain/model/species";

export const Route = createFileRoute("/_authenticated/catalog")({
	component: CatalogPage,
});

const skeletonCells = Array.from({ length: 12 }, (_, index) => index);

function CatalogPage() {
	const { useCases } = useAuth();
	const [selectedSpecies, setSelectedSpecies] = useState<Species | null>(null);
	const [detailsOpen, setDetailsOpen] = useState(false);
	const catalogQuery = useQuery(catalogSpeciesQueryOptions(useCases));

	const openSpecies = (species: Species) => {
		setSelectedSpecies(species);
		setDetailsOpen(true);
	};

	return (
		<div>
			<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
				<section className="grid border-x border-b lg:grid-cols-[1fr_18rem]">
					<div className="px-5 py-10 sm:px-8 sm:py-12 lg:px-10 lg:py-14">
						<p className="mb-7 flex items-center gap-2 text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
							<span className="size-1.5 bg-success" aria-hidden="true" />
							Live archive / All regions
						</p>
						<h1 className="text-[clamp(3rem,7vw,6.5rem)] leading-[0.88] font-medium tracking-[-0.075em] uppercase">
							Field
							<br />
							<span className="text-muted-foreground">Catalog.</span>
						</h1>
						<p className="mt-7 max-w-lg text-[0.6875rem] leading-6 text-muted-foreground sm:text-xs">
							Every creature leaves a signal. Study the known species, read
							their base attributes, and prepare for your next encounter.
						</p>
					</div>
					<div className="flex items-end justify-between border-t px-5 py-6 sm:px-8 lg:flex-col lg:items-start lg:justify-between lg:border-t-0 lg:border-l lg:px-8 lg:py-10">
						<div>
							<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
								Species indexed
							</p>
							<p className="mt-2 text-4xl font-medium tracking-[-0.06em]">
								{catalogQuery.data
									? String(catalogQuery.data.length).padStart(2, "0")
									: "––"}
							</p>
						</div>
						<p className="text-right text-[0.5rem] leading-5 tracking-[0.12em] text-muted-foreground uppercase lg:text-left">
							Select a specimen
							<br />
							to open its record
						</p>
					</div>
				</section>

				{catalogQuery.isPending ? (
					<div
						className="grid grid-cols-2 gap-px border-x border-b bg-border sm:grid-cols-3 lg:grid-cols-4 2xl:grid-cols-6"
						role="status"
						aria-label="Loading monster catalog"
						aria-busy="true"
					>
						{skeletonCells.map((cell) => (
							<div
								key={cell}
								className="aspect-square animate-pulse bg-muted/60 motion-reduce:animate-none"
							/>
						))}
					</div>
				) : catalogQuery.isError ? (
					<section className="flex min-h-72 flex-col items-center justify-center border-x border-b px-6 py-14 text-center">
						<p className="text-[0.5625rem] tracking-[0.16em] text-destructive uppercase">
							Archive signal interrupted
						</p>
						<h2 className="mt-4 text-2xl font-medium tracking-[-0.05em]">
							The field index is out of range.
						</h2>
						<p className="mt-3 max-w-sm text-xs leading-6 text-muted-foreground">
							We could not retrieve the species records. Check your connection
							and try to establish the link again.
						</p>
						<Button
							variant="outline"
							className="mt-6"
							onClick={() => void catalogQuery.refetch()}
							disabled={catalogQuery.isFetching}
						>
							<RotateCcw aria-hidden="true" />
							{catalogQuery.isFetching ? "Reconnecting…" : "Retry connection"}
						</Button>
					</section>
				) : catalogQuery.data.length === 0 ? (
					<section className="border-x border-b px-6 py-20 text-center">
						<p className="text-[0.5625rem] tracking-[0.16em] text-muted-foreground uppercase">
							No signals found
						</p>
						<h2 className="mt-4 text-2xl tracking-[-0.05em]">
							The archive is waiting for its first discovery.
						</h2>
					</section>
				) : (
					<ol className="grid grid-cols-2 gap-px border-x border-b bg-border sm:grid-cols-3 lg:grid-cols-4 2xl:grid-cols-6">
						{catalogQuery.data.map((species, index) => (
							<SpeciesCard
								key={species.id}
								species={species}
								index={index}
								onSelect={openSpecies}
							/>
						))}
					</ol>
				)}
			</main>

			<footer className="flex flex-wrap items-center justify-between gap-2 border-t px-4 py-4 text-[0.5rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-8 lg:px-12">
				<span>Monster Tamer / Research division</span>
				<span>Catalog protocol / MT-01</span>
			</footer>

			<SpeciesDetails
				species={selectedSpecies}
				open={detailsOpen}
				onOpenChange={setDetailsOpen}
				onCloseComplete={() => setSelectedSpecies(null)}
			/>
		</div>
	);
}
