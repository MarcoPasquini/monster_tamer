import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ArrowDown, ArrowUp, Check, X } from "lucide-react";
import { useReducer, useState } from "react";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { getTeamSaveErrorMessage } from "@/features/collection/adapter/inbound/react/team-error-message";
import { collectionGateway } from "@/features/collection/config/collection";
import type {
	CurrentTeam,
	OwnedMonster,
} from "@/features/collection/domain/model/owned-monster";
import {
	createTeamDraft,
	getTeamSelectionBlock,
	getTeamValidationMessage,
	isTeamDraftDirty,
	MAX_TEAM_SIZE,
	type TeamDraftAction,
	teamDraftReducer,
	validateTeamDraft,
} from "@/features/collection/domain/model/team-draft";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

interface TeamEditorProps {
	team: CurrentTeam;
	monsters: OwnedMonster[];
}

const TEAM_SLOT_POSITIONS = [1, 2, 3] as const;

interface SaveTeamVariables {
	monsterIds: string[];
	expectedVersion: number;
}

export function TeamEditor({ team, monsters }: TeamEditorProps) {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const [draft, dispatch] = useReducer(teamDraftReducer, team, createTeamDraft);
	const [baseVersion, setBaseVersion] = useState(team.version);
	const [reconcileRequired, setReconcileRequired] = useState(false);
	const saveMutation = useMutation({
		mutationFn: async (variables: SaveTeamVariables) =>
			collectionGateway.saveCurrentTeam({
				accessToken: await requireAccessToken(useCases),
				...variables,
			}),
		onSuccess: async (savedTeam) => {
			queryClient.setQueryData(gameQueryKeys.currentTeam, savedTeam);
			setBaseVersion(savedTeam.version);
			setReconcileRequired(false);
			await queryClient.invalidateQueries({ queryKey: gameQueryKeys.roster });
		},
		onError: async (error) => {
			if (
				error instanceof ApiError &&
				["TEAM_VERSION_CONFLICT", "NETWORK_ERROR"].includes(error.code)
			) {
				setReconcileRequired(true);
				await Promise.all([
					queryClient.invalidateQueries({
						queryKey: gameQueryKeys.currentTeam,
					}),
					queryClient.invalidateQueries({ queryKey: gameQueryKeys.roster }),
				]);
			}
		},
	});
	const monstersById = new Map(
		monsters.map((monster) => [monster.id, monster]),
	);
	const issues = validateTeamDraft(draft, monsters);
	const dirty = isTeamDraftDirty(draft, team);

	const updateDraft = (action: TeamDraftAction) => {
		dispatch(action);
		saveMutation.reset();
	};
	const cancel = () => {
		dispatch({ type: "reset", monsterIds: createTeamDraft(team).monsterIds });
		setBaseVersion(team.version);
		setReconcileRequired(false);
		saveMutation.reset();
	};
	const save = () => {
		saveMutation.mutate({
			monsterIds: draft.monsterIds,
			expectedVersion: reconcileRequired ? team.version : baseVersion,
		});
	};

	return (
		<div className="grid border-x border-b lg:grid-cols-[1.25fr_1fr]">
			<section
				className="px-5 py-8 sm:px-8 lg:px-10"
				aria-labelledby="formation-title"
			>
				<div className="flex items-end justify-between gap-4 border-b pb-5">
					<div>
						<p className="text-[0.5rem] tracking-[0.14em] text-muted-foreground uppercase">
							Draft formation / {draft.monsterIds.length} of {MAX_TEAM_SIZE}
						</p>
						<h2
							id="formation-title"
							className="mt-2 text-2xl tracking-[-0.05em] uppercase"
						>
							Arrange your slots
						</h2>
					</div>
					{dirty ? (
						<span className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
							Unsaved changes
						</span>
					) : null}
				</div>

				{saveMutation.isError && (
					<p
						className="mt-5 border-l-2 border-destructive pl-4 text-xs leading-6 text-destructive"
						role="alert"
					>
						{getTeamSaveErrorMessage(saveMutation.error)}
					</p>
				)}
				{reconcileRequired && !saveMutation.isPending && (
					<p
						className="mt-5 text-xs leading-6 text-muted-foreground"
						role="status"
					>
						The latest saved formation is loaded. Your draft remains available
						for review; saving again explicitly applies it to that version.
					</p>
				)}
				{saveMutation.isSuccess && !dirty && (
					<p
						className="mt-5 flex items-center gap-2 text-xs text-success"
						role="status"
					>
						<Check className="size-4" aria-hidden="true" />
						Team saved. Base Camp now uses this formation.
					</p>
				)}

				<ol className="mt-6 space-y-3">
					{TEAM_SLOT_POSITIONS.map((slotPosition) => {
						const slotIndex = slotPosition - 1;
						const monsterId = draft.monsterIds[slotIndex];
						const monster = monsterId ? monstersById.get(monsterId) : undefined;
						const replacements = monsters.filter(
							(candidate) =>
								candidate.id !== monsterId &&
								!draft.monsterIds.includes(candidate.id) &&
								candidate.status === "AVAILABLE" &&
								candidate.currentHp > 0,
						);
						return (
							<li key={slotPosition} className="border p-4 sm:p-5">
								<div className="flex items-center justify-between gap-3 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
									<span>Slot {String(slotIndex + 1).padStart(2, "0")}</span>
									<span>{monster ? monster.elementType : "Empty"}</span>
								</div>
								{monsterId ? (
									<div className="mt-4">
										<div className="flex min-w-0 items-center gap-4">
											{monster ? (
												<img
													src={monster.imageUrl}
													alt=""
													className="size-16 shrink-0 object-contain"
												/>
											) : null}
											<div className="min-w-0 flex-1">
												<h3 className="truncate text-sm font-semibold uppercase">
													{monster?.speciesName ?? "Unavailable monster"}
												</h3>
												<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
													{monster
														? `Level ${monster.level} / ${monster.currentHp} of ${monster.maxHp} HP`
														: "Remove it from the draft before saving."}
												</p>
											</div>
											<Button
												variant="outline"
												size="sm"
												disabled={saveMutation.isPending}
												onClick={() =>
													updateDraft({ type: "remove", monsterId })
												}
											>
												<X aria-hidden="true" />
												Remove
											</Button>
										</div>
										<div className="mt-4 flex flex-wrap items-center gap-2 border-t pt-4">
											<Button
												variant="ghost"
												size="xs"
												disabled={slotIndex === 0 || saveMutation.isPending}
												onClick={() =>
													updateDraft({
														type: "move",
														monsterId,
														direction: -1,
													})
												}
											>
												<ArrowUp aria-hidden="true" />
												Move earlier
											</Button>
											<Button
												variant="ghost"
												size="xs"
												disabled={
													slotIndex >= draft.monsterIds.length - 1 ||
													saveMutation.isPending
												}
												onClick={() =>
													updateDraft({ type: "move", monsterId, direction: 1 })
												}
											>
												<ArrowDown aria-hidden="true" />
												Move later
											</Button>
										</div>
										{replacements.length > 0 && (
											<div className="mt-4">
												<label
													htmlFor={`replace-${slotIndex}`}
													className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase"
												>
													Replace this monster
												</label>
												<select
													id={`replace-${slotIndex}`}
													className="mt-2 h-11 w-full border border-input bg-background px-3 text-xs focus-visible:outline-1 focus-visible:outline-ring"
													value=""
													disabled={saveMutation.isPending}
													onChange={(event) => {
														if (event.target.value) {
															updateDraft({
																type: "replace",
																slotIndex,
																monsterId: event.target.value,
															});
														}
													}}
												>
													<option value="">Choose a replacement…</option>
													{replacements.map((candidate) => (
														<option key={candidate.id} value={candidate.id}>
															{candidate.speciesName} / Level {candidate.level}
														</option>
													))}
												</select>
											</div>
										)}
									</div>
								) : (
									<p className="mt-5 text-xs leading-6 text-muted-foreground">
										Add an available monster from your collection.
									</p>
								)}
							</li>
						);
					})}
				</ol>

				{issues.length > 0 && (
					<ul
						className="mt-5 space-y-2 text-xs text-destructive"
						aria-label="Team validation"
					>
						{issues.map((issue) => (
							<li key={issue}>{getTeamValidationMessage(issue)}</li>
						))}
					</ul>
				)}
				<div className="mt-7 flex flex-wrap gap-3 border-t pt-6">
					<Button
						disabled={!dirty || issues.length > 0 || saveMutation.isPending}
						onClick={save}
					>
						{saveMutation.isPending ? "Saving team…" : "Save team"}
					</Button>
					<Button
						variant="outline"
						disabled={(!dirty && !reconcileRequired) || saveMutation.isPending}
						onClick={cancel}
					>
						Cancel changes
					</Button>
				</div>
			</section>

			<section
				className="border-t px-5 py-8 sm:px-8 lg:border-t-0 lg:border-l lg:px-10"
				aria-labelledby="available-title"
			>
				<p className="text-[0.5rem] tracking-[0.14em] text-muted-foreground uppercase">
					Owned collection / Selection
				</p>
				<h2
					id="available-title"
					className="mt-2 border-b pb-5 text-2xl tracking-[-0.05em] uppercase"
				>
					Available monsters
				</h2>
				{monsters.length === 0 ? (
					<p className="py-10 text-xs text-muted-foreground">
						Your collection is empty.
					</p>
				) : (
					<ol className="divide-y">
						{monsters.map((monster) => {
							const blockReason = getTeamSelectionBlock(monster, draft);
							return (
								<li key={monster.id} className="py-5">
									<div className="flex items-center gap-4">
										<img
											src={monster.imageUrl}
											alt=""
											className="size-14 shrink-0 object-contain"
										/>
										<div className="min-w-0">
											<h3 className="truncate text-xs font-semibold uppercase">
												{monster.speciesName}
											</h3>
											<p className="mt-1 text-[0.5rem] text-muted-foreground uppercase">
												Level {monster.level} / {monster.currentHp} HP /{" "}
												{monster.status.replace("_", " ")}
											</p>
										</div>
									</div>
									<Button
										variant="outline"
										size="sm"
										className="mt-3 w-full"
										disabled={blockReason !== null || saveMutation.isPending}
										onClick={() =>
											updateDraft({ type: "add", monsterId: monster.id })
										}
									>
										{blockReason ?? "Add to team"}
									</Button>
								</li>
							);
						})}
					</ol>
				)}
			</section>
		</div>
	);
}
