import { useQuery } from "@tanstack/react-query";
import { AsciiMonster } from "@/components/monster/ascii-monster";
import { getSpeciesAsciiArt } from "@/features/catalog/adapter/outbound/http/catalog-http-gateway";
import type { Species } from "@/features/catalog/domain/model/species";

interface SpeciesArtworkProps {
	species: Species;
	facing?: "front" | "back";
	animated?: boolean;
	decorative?: boolean;
	className?: string;
	fallbackClassName?: string;
}

export function SpeciesArtwork({
	species,
	facing = "front",
	animated = false,
	decorative = false,
	className,
	fallbackClassName,
}: SpeciesArtworkProps) {
	const asciiArtQuery = useQuery({
		queryKey: ["catalog", "species-ascii-art", species.asciiArtUrl],
		queryFn: () => getSpeciesAsciiArt({ asciiArtUrl: species.asciiArtUrl }),
		staleTime: Number.POSITIVE_INFINITY,
	});
	const art = asciiArtQuery.data;

	if (!art) {
		return (
			<img
				src={species.imageUrl}
				alt={decorative ? "" : `${species.name}, ${facing} view`}
				loading="lazy"
				decoding="async"
				draggable={false}
				className={fallbackClassName}
			/>
		);
	}

	return (
		<AsciiMonster
			frames={
				animated
					? art.animations.idle.frames.map((frame) => frame[facing])
					: [art.views[facing]]
			}
			frameDurationMs={art.animations.idle.frameDurationMs}
			animated={animated}
			name={species.name}
			facing={facing}
			decorative={decorative}
			className={className}
		/>
	);
}
