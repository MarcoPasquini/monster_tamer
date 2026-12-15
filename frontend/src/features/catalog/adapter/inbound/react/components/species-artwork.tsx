import type { Species } from "@/features/catalog/domain/model/species";

interface SpeciesArtworkProps {
	species: Species;
	decorative?: boolean;
	className?: string;
}

export function SpeciesArtwork({
	species,
	decorative = false,
	className,
}: SpeciesArtworkProps) {
	return (
		<img
			src={species.imageUrl}
			alt={decorative ? "" : `${species.name} sprite`}
			loading="lazy"
			decoding="async"
			draggable={false}
			className={className}
		/>
	);
}
