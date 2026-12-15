import { Dialog } from "@base-ui/react/dialog";
import { X } from "lucide-react";
import type { Species } from "@/features/catalog/domain/model/species";
import { SpeciesArtwork } from "./species-artwork";
import { speciesStyle } from "./species-theme";

interface SpeciesDetailsProps {
	species: Species | null;
	open: boolean;
	onOpenChange: (open: boolean) => void;
	onCloseComplete: () => void;
}

export function SpeciesDetails({
	species,
	open,
	onOpenChange,
	onCloseComplete,
}: SpeciesDetailsProps) {
	return (
		<Dialog.Root
			open={open}
			onOpenChange={onOpenChange}
			onOpenChangeComplete={(isOpen) => {
				if (!isOpen) {
					onCloseComplete();
				}
			}}
		>
			<Dialog.Portal>
				<Dialog.Backdrop className="fixed inset-0 z-40 bg-foreground/25 backdrop-blur-[2px] transition-opacity duration-300 data-ending-style:opacity-0 data-starting-style:opacity-0 motion-reduce:transition-none" />
				<Dialog.Popup className="fixed inset-x-0 bottom-0 z-50 flex h-[92svh] flex-col overflow-hidden border-t bg-background shadow-2xl transition-[transform,opacity] duration-300 ease-out data-ending-style:translate-y-full data-ending-style:opacity-0 data-starting-style:translate-y-full data-starting-style:opacity-0 motion-reduce:transition-none sm:inset-y-0 sm:right-auto sm:left-0 sm:h-svh sm:w-[min(32rem,92vw)] sm:border-r sm:border-t-0 sm:data-ending-style:translate-y-0 sm:data-ending-style:-translate-x-full sm:data-starting-style:translate-y-0 sm:data-starting-style:-translate-x-full">
					{species && (
						<>
							<div className="relative z-20 flex h-14 shrink-0 items-center justify-between border-b bg-background pl-5">
								<span className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase">
									Specimen record / {species.code}
								</span>
								<Dialog.Close
									className="flex size-14 items-center justify-center border-l transition-colors hover:bg-primary hover:text-primary-foreground focus-visible:outline-1 focus-visible:outline-ring"
									aria-label="Close specimen details"
								>
									<X className="size-4" aria-hidden="true" />
								</Dialog.Close>
								<span
									className="absolute top-1.5 left-1/2 h-0.5 w-10 -translate-x-1/2 bg-border sm:hidden"
									aria-hidden="true"
								/>
							</div>

							<div className="min-h-0 flex-1 overflow-y-auto overscroll-contain">
								<div
									className="relative overflow-hidden border-b bg-[var(--species-surface)]"
									style={speciesStyle(species.type)}
								>
									<div
										className="catalog-detail-grid absolute inset-0 opacity-35"
										aria-hidden="true"
									/>
									<span className="absolute top-4 left-5 text-[0.5625rem] tracking-[0.14em] text-foreground/50 uppercase">
										Visual record / Sprite
									</span>
									<span
										className="absolute top-4 right-5 size-2 bg-[var(--species-accent)] signal-dot"
										aria-hidden="true"
									/>
									<div className="specimen-frame relative mx-auto flex aspect-square w-full max-w-[25rem] items-center justify-center p-10 sm:p-12">
										<SpeciesArtwork
											species={species}
											className="size-full object-contain"
										/>
									</div>
									<div className="absolute right-5 bottom-4 left-5 flex items-center justify-between text-[0.5rem] tracking-[0.13em] text-foreground/50 uppercase">
										<span>Signal acquired</span>
										<span>MT / {species.code}</span>
									</div>
								</div>

								<div className="px-5 py-8 sm:px-8">
									<div className="flex items-start justify-between gap-5">
										<div>
											<p className="mb-3 text-[0.5625rem] tracking-[0.16em] text-muted-foreground uppercase">
												Registered species
											</p>
											<Dialog.Title className="text-4xl font-medium tracking-[-0.065em] uppercase">
												{species.name}
											</Dialog.Title>
										</div>
										<span
											className="mt-1 flex shrink-0 items-center gap-2 border border-foreground/15 px-2.5 py-2 text-[0.5625rem] tracking-[0.12em] uppercase"
											style={speciesStyle(species.type)}
										>
											<span
												className="size-1.5 bg-[var(--species-accent)]"
												aria-hidden="true"
											/>
											{species.type}
										</span>
									</div>

									<Dialog.Description className="mt-6 text-xs leading-6 text-muted-foreground">
										{species.description}
									</Dialog.Description>

									<section className="mt-9" aria-labelledby="base-stats-title">
										<div className="mb-4 flex items-center justify-between border-b pb-3">
											<h3
												id="base-stats-title"
												className="text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
											>
												Base readings
											</h3>
											<span className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
												Level 01
											</span>
										</div>
										<dl className="space-y-4">
											{[
												{
													label: "Vitality",
													code: "HP",
													value: species.baseStats.hp,
													max: 150,
												},
												{
													label: "Attack",
													code: "ATK",
													value: species.baseStats.attack,
													max: 35,
												},
												{
													label: "Speed",
													code: "SPD",
													value: species.baseStats.speed,
													max: 35,
												},
											].map((stat) => (
												<div key={stat.code}>
													<div className="mb-2 grid grid-cols-[1fr_auto_auto] items-baseline gap-4 text-[0.625rem]">
														<dt className="tracking-[0.08em] text-muted-foreground uppercase">
															{stat.label} / {stat.code}
														</dt>
														<dd className="text-[0.5rem] text-muted-foreground">
															MAX {stat.max}
														</dd>
														<dd className="w-7 text-right font-semibold">
															{stat.value}
														</dd>
													</div>
													<div className="h-1 bg-muted">
														<div
															className="h-full bg-foreground transition-[width] duration-500"
															style={{
																width: `${Math.min(100, (stat.value / stat.max) * 100)}%`,
															}}
														/>
													</div>
												</div>
											))}
										</dl>
									</section>

									<section className="mt-10" aria-labelledby="abilities-title">
										<div className="mb-1 flex items-center justify-between border-b pb-3">
											<h3
												id="abilities-title"
												className="text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
											>
												Known abilities
											</h3>
											<span className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
												{String(species.abilities.length).padStart(2, "0")}{" "}
												records
											</span>
										</div>
										<ol>
											{species.abilities.map((ability, index) => (
												<li key={ability.id} className="border-b py-5">
													<div className="flex items-start gap-4">
														<span className="pt-0.5 text-[0.5rem] text-muted-foreground">
															{String(index + 1).padStart(2, "0")}
														</span>
														<div className="min-w-0 flex-1">
															<div className="flex flex-wrap items-center justify-between gap-2">
																<h4 className="text-xs font-semibold tracking-[-0.02em] uppercase">
																	{ability.name}
																</h4>
																<span className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
																	{ability.type}
																</span>
															</div>
															<p className="mt-2 text-[0.6875rem] leading-5 text-muted-foreground">
																{ability.description}
															</p>
															<div className="mt-3 flex gap-5 text-[0.5rem] tracking-[0.1em] uppercase">
																<span className="text-muted-foreground">
																	Power{" "}
																	<strong className="ml-1 text-foreground">
																		{ability.power}
																	</strong>
																</span>
																<span className="text-muted-foreground">
																	Accuracy{" "}
																	<strong className="ml-1 text-foreground">
																		{ability.accuracy}%
																	</strong>
																</span>
															</div>
														</div>
													</div>
												</li>
											))}
										</ol>
									</section>
								</div>
							</div>
						</>
					)}
				</Dialog.Popup>
			</Dialog.Portal>
		</Dialog.Root>
	);
}
