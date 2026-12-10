import { ArrowUpRight } from "lucide-react";
import type { Species } from "@/features/catalog/domain/model/species";
import { SpeciesArtwork } from "./species-artwork";
import { speciesStyle } from "./species-theme";

interface SpeciesCardProps {
	species: Species;
	index: number;
	onSelect: (species: Species) => void;
}

export function SpeciesCard({ species, index, onSelect }: SpeciesCardProps) {
	return (
		<li className="min-w-0">
			<button
				type="button"
				className="group relative aspect-square w-full overflow-hidden bg-[var(--species-surface)] text-left shadow-none transition-shadow duration-200 hover:z-10 hover:shadow-[0_0_0_2px_var(--species-accent)] focus-visible:z-10 focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-[var(--species-accent)]"
				style={speciesStyle(species.type)}
				onClick={() => onSelect(species)}
				aria-label={`Inspect ${species.name}, ${species.type.toLowerCase()} type`}
				aria-haspopup="dialog"
			>
				<span className="absolute top-3 left-3 z-20 text-[0.5625rem] tracking-[0.14em] text-foreground/55 sm:top-4 sm:left-4">
					{String(index + 1).padStart(3, "0")}
				</span>
				<span className="absolute top-3 right-3 z-20 flex items-center gap-1.5 text-[0.5rem] tracking-[0.12em] text-foreground/60 uppercase sm:top-4 sm:right-4 sm:text-[0.5625rem]">
					<span
						className="size-1.5 bg-[var(--species-accent)]"
						aria-hidden="true"
					/>
					{species.type}
				</span>

				<span className="absolute inset-[17%_9%_27%] flex items-center justify-center">
					<span
						className="absolute size-[78%] rounded-full bg-[var(--species-accent)]/10 opacity-0 blur-2xl transition-opacity duration-500 group-hover:opacity-100"
						aria-hidden="true"
					/>
					<SpeciesArtwork
						species={species}
						decorative
						className="relative text-[clamp(0.45rem,1.15vw,0.95rem)] leading-[1.05] text-foreground transition-transform duration-500 ease-out group-hover:-translate-y-1.5 group-hover:scale-110 motion-reduce:transition-none motion-reduce:group-hover:transform-none"
						fallbackClassName="relative size-full object-contain transition-transform duration-500 ease-out group-hover:-translate-y-1.5 group-hover:scale-110 group-hover:-rotate-2 group-focus-visible:-translate-y-1.5 group-focus-visible:scale-110 motion-reduce:transition-none motion-reduce:group-hover:transform-none"
					/>
					<span
						className="catalog-card-scan absolute right-[8%] left-[8%] h-px bg-[var(--species-accent)] opacity-0 group-hover:opacity-70"
						aria-hidden="true"
					/>
				</span>

				<span className="absolute inset-x-0 bottom-0 flex h-[24%] min-h-12 flex-col justify-center border-t border-foreground/10 bg-background/80 px-3 backdrop-blur-sm sm:px-4">
					<span className="flex items-center justify-between gap-2">
						<span className="truncate text-[0.6875rem] font-semibold tracking-[-0.03em] uppercase sm:text-xs">
							{species.name}
						</span>
						<ArrowUpRight
							className="size-3.5 shrink-0 text-muted-foreground transition-transform duration-200 group-hover:translate-x-0.5 group-hover:-translate-y-0.5 group-hover:text-[var(--species-accent)]"
							aria-hidden="true"
						/>
					</span>
					<span className="mt-1 truncate text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
						Open specimen file
					</span>
				</span>
			</button>
		</li>
	);
}
