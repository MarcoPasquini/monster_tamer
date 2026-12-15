import { SpeciesArtwork } from "@/features/catalog/adapter/inbound/react/components/species-artwork";
import { speciesStyle } from "@/features/catalog/adapter/inbound/react/components/species-theme";
import type { Species } from "@/features/catalog/domain/model/species";

interface StarterFieldProps {
	species: Species[];
	value: string;
	disabled: boolean;
	error?: string;
	onChange: (speciesId: string) => void;
	onBlur: () => void;
}

export function StarterField({
	species,
	value,
	disabled,
	error,
	onChange,
	onBlur,
}: StarterFieldProps) {
	return (
		<fieldset aria-describedby={error ? "starter-error" : undefined}>
			<legend className="text-[0.625rem] font-medium tracking-[0.16em] uppercase">
				Choose your starter
			</legend>
			<p className="mt-3 max-w-xl text-xs leading-6 text-muted-foreground">
				Your first companion starts at level 1 with full health. Compare its
				type, base readings, and abilities.
			</p>
			<div className="mt-6 grid gap-px border bg-border sm:grid-cols-2 xl:grid-cols-3">
				{species.map((candidate) => {
					const selected = value === candidate.id;
					return (
						<label
							key={candidate.id}
							className="group relative min-w-0 cursor-pointer bg-background p-5 transition-colors focus-within:outline-2 focus-within:outline-offset-[-2px] focus-within:outline-ring has-disabled:cursor-not-allowed has-disabled:opacity-50"
							style={speciesStyle(candidate.type)}
						>
							<input
								type="radio"
								name="starterSpeciesId"
								value={candidate.id}
								checked={selected}
								disabled={disabled}
								onChange={() => onChange(candidate.id)}
								onBlur={onBlur}
								className="sr-only"
								aria-invalid={Boolean(error)}
							/>
							<span
								className={`absolute inset-0 border-2 ${selected ? "border-foreground" : "border-transparent group-hover:border-foreground/25"}`}
								aria-hidden="true"
							/>
							<span className="flex items-center justify-between gap-3 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase">
								<span>{candidate.type}</span>
								<span className={selected ? "text-foreground" : undefined}>
									{selected ? "Selected" : "Available"}
								</span>
							</span>
							<span className="relative mx-auto flex aspect-square w-full max-w-48 items-center justify-center">
								<SpeciesArtwork
									species={candidate}
									decorative
									className="text-[0.55rem] leading-[1.05] text-foreground"
									fallbackClassName="size-full object-contain"
								/>
							</span>
							<span className="relative block text-xl font-medium tracking-[-0.05em] uppercase">
								{candidate.name}
							</span>
							<span className="relative mt-5 grid grid-cols-3 gap-2 border-t pt-4 text-center text-[0.5625rem] tracking-[0.08em] uppercase">
								<span>
									HP{" "}
									<strong className="block text-sm">
										{candidate.baseStats.hp}
									</strong>
								</span>
								<span>
									ATK{" "}
									<strong className="block text-sm">
										{candidate.baseStats.attack}
									</strong>
								</span>
								<span>
									SPD{" "}
									<strong className="block text-sm">
										{candidate.baseStats.speed}
									</strong>
								</span>
							</span>
							<span className="relative mt-4 block text-[0.625rem] leading-5 text-muted-foreground">
								{candidate.abilities.map((ability) => ability.name).join(" / ")}
							</span>
						</label>
					);
				})}
			</div>
			{error && (
				<p
					id="starter-error"
					className="mt-3 text-xs text-destructive"
					role="alert"
				>
					{error}
				</p>
			)}
		</fieldset>
	);
}
