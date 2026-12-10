import { Pause, Play } from "lucide-react";
import { useState } from "react";
import { useReducedMotion } from "@/components/monster/use-reduced-motion";
import { Button } from "@/components/ui/button";
import type { Species } from "@/features/catalog/domain/model/species";
import { SpeciesArtwork } from "./species-artwork";

interface SpeciesInteractiveArtworkProps {
	species: Species;
}

export function SpeciesInteractiveArtwork({
	species,
}: SpeciesInteractiveArtworkProps) {
	const [facing, setFacing] = useState<"front" | "back">("front");
	const [animated, setAnimated] = useState(true);
	const reducedMotion = useReducedMotion();

	return (
		<>
			<div className="specimen-frame relative mx-auto flex aspect-square w-full max-w-[25rem] items-center justify-center p-12 sm:p-14">
				<SpeciesArtwork
					species={species}
					facing={facing}
					animated={animated && !reducedMotion}
					className="text-[clamp(0.55rem,3vw,1.25rem)] leading-[1.08] text-foreground"
					fallbackClassName="size-full object-contain"
				/>
			</div>
			<div className="absolute right-5 bottom-11 left-5 flex items-center justify-center gap-1">
				{(["front", "back"] as const).map((view) => (
					<Button
						key={view}
						type="button"
						variant={facing === view ? "default" : "outline"}
						size="xs"
						aria-pressed={facing === view}
						onClick={() => setFacing(view)}
					>
						{view}
					</Button>
				))}
				<Button
					type="button"
					variant="outline"
					size="xs"
					aria-pressed={animated && !reducedMotion}
					disabled={reducedMotion}
					onClick={() => setAnimated((current) => !current)}
				>
					{animated && !reducedMotion ? (
						<Pause aria-hidden="true" />
					) : (
						<Play aria-hidden="true" />
					)}
					{reducedMotion ? "Static" : animated ? "Pause" : "Idle"}
				</Button>
			</div>
		</>
	);
}
