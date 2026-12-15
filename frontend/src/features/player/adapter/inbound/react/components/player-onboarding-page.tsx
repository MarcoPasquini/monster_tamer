import { useForm } from "@tanstack/react-form";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Navigate, useNavigate } from "@tanstack/react-router";
import { RotateCcw } from "lucide-react";
import { useEffect } from "react";
import { z } from "zod";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { catalogSpeciesQueryOptions } from "@/features/catalog/adapter/inbound/react/catalog-queries";
import { getInitializationErrorMessage } from "@/features/player/adapter/inbound/react/initialization-error-message";
import {
	playerInitializationQueryOptions,
	playerProfileQueryOptions,
} from "@/features/player/adapter/inbound/react/player-queries";
import { playerUseCases } from "@/features/player/config/player";
import {
	createInitializationSubmission,
	getProfileDestination,
	type InitializationFormValues,
	type InitializationSubmission,
	isInitializationInProgress,
	type PlayerProfile,
} from "@/features/player/domain/model/player-profile";
import { ApiError } from "@/lib/http/api-error";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";
import { InitializationRecovery } from "./initialization-recovery";
import { StarterField } from "./starter-field";

const onboardingFormSchema = z.object({
	displayName: z.string().refine((value) => {
		const length = value.trim().length;
		return length === 0 || (length >= 3 && length <= 32);
	}, "Use 3–32 characters, or leave the display name empty."),
	starterSpeciesId: z.string().min(1, "Choose one starter species."),
});

function firstValidationMessage(
	errors: readonly unknown[],
): string | undefined {
	const error = errors[0];
	if (typeof error === "string") {
		return error;
	}
	if (error && typeof error === "object" && "message" in error) {
		return typeof error.message === "string" ? error.message : undefined;
	}
	return undefined;
}

export function PlayerOnboardingPage() {
	const { useCases } = useAuth();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));

	if (profileQuery.isPending) {
		return (
			<OnboardingMessage
				label="Player profile / Loading"
				title="Reading your field record…"
			/>
		);
	}

	if (profileQuery.isError) {
		return (
			<OnboardingMessage
				label="Player profile / Unavailable"
				title="We could not read your field record."
				description="Your initialization state has not been changed. Try the profile request again."
				onRetry={() => void profileQuery.refetch()}
				isRetrying={profileQuery.isFetching}
			/>
		);
	}

	if (profileQuery.data.initialized) {
		return <Navigate to="/" replace />;
	}

	return <OnboardingContent profile={profileQuery.data} />;
}

interface OnboardingContentProps {
	profile: PlayerProfile;
}

function OnboardingContent({ profile }: OnboardingContentProps) {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const navigate = useNavigate();
	const catalogQuery = useQuery(catalogSpeciesQueryOptions(useCases));
	const initializationQuery = useQuery(
		playerInitializationQueryOptions(useCases),
	);
	const initializeMutation = useMutation({
		mutationFn: async (submission: InitializationSubmission) =>
			playerUseCases.initializeGame({
				accessToken: await requireAccessToken(useCases),
				submission,
			}),
		onSuccess: async (result) => {
			queryClient.setQueryData(gameQueryKeys.playerProfile, result.profile);
			await Promise.all(
				[
					gameQueryKeys.playerInitialization,
					gameQueryKeys.roster,
					gameQueryKeys.currentTeam,
					gameQueryKeys.wallet,
				].map((queryKey) => queryClient.invalidateQueries({ queryKey })),
			);
			await navigate({ to: "/", replace: true });
		},
		onError: async (error) => {
			if (
				error instanceof ApiError &&
				["INITIALIZATION_IN_PROGRESS", "GAME_ALREADY_INITIALIZED"].includes(
					error.code,
				)
			) {
				await queryClient.invalidateQueries({
					queryKey: gameQueryKeys.playerProfile,
				});
			}
			await queryClient.invalidateQueries({
				queryKey: gameQueryKeys.playerInitialization,
			});
		},
	});
	const form = useForm({
		defaultValues: {
			displayName: profile.displayName ?? "",
			starterSpeciesId: "",
		} satisfies InitializationFormValues,
		validators: {
			onChange: onboardingFormSchema,
			onSubmit: onboardingFormSchema,
		},
		onSubmit: ({ value }) => {
			initializeMutation.mutate(createInitializationSubmission(value));
		},
	});
	const initialization = initializationQuery.data;
	const destination = getProfileDestination(profile, "/onboarding");

	useEffect(() => {
		if (initialization?.initialized) {
			void queryClient.invalidateQueries({
				queryKey: gameQueryKeys.playerProfile,
			});
		}
	}, [initialization?.initialized, queryClient]);

	if (destination) {
		return <Navigate to={destination} replace />;
	}

	const initializationConflict =
		initializeMutation.error instanceof ApiError &&
		initializeMutation.error.code === "INITIALIZATION_IN_PROGRESS";
	const recovering =
		initialization && isInitializationInProgress(initialization.status);

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-16 sm:px-8 lg:px-12">
			<section className="border-x border-b px-5 py-10 sm:px-8 sm:py-12 lg:px-10">
				<p className="text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
					First launch / Field registration
				</p>
				<h1 className="mt-6 max-w-4xl text-[clamp(2.8rem,6vw,5.8rem)] leading-[0.92] font-medium tracking-[-0.07em] uppercase">
					Begin your
					<br />
					<span className="text-muted-foreground">field record.</span>
				</h1>
				<p className="mt-6 max-w-xl text-xs leading-6 text-muted-foreground">
					Choose a name and your first companion. Setup creates your collection
					and wallet as one recoverable operation.
				</p>
			</section>

			<div className="border-x border-b px-5 py-8 sm:px-8 lg:px-10 lg:py-10">
				{initializationQuery.isPending ? (
					<p className="text-xs text-muted-foreground" role="status">
						Checking for an existing setup operation…
					</p>
				) : initializationQuery.isError ? (
					<section className="max-w-2xl border-y py-8">
						<p className="text-sm text-destructive" role="alert">
							We could not check for an existing setup operation.
						</p>
						<Button
							variant="outline"
							className="mt-5"
							disabled={initializationQuery.isFetching}
							onClick={() => void initializationQuery.refetch()}
						>
							<RotateCcw aria-hidden="true" />
							Retry status check
						</Button>
					</section>
				) : (recovering || initializationConflict) && initialization ? (
					<InitializationRecovery
						initialization={initialization}
						canResume={Boolean(initializeMutation.variables)}
						isPending={initializeMutation.isPending}
						onResume={() => {
							if (initializeMutation.variables) {
								initializeMutation.mutate(initializeMutation.variables);
							}
						}}
						onRefresh={() => void initializationQuery.refetch()}
					/>
				) : (
					<form
						className="max-w-6xl"
						onSubmit={(event) => {
							event.preventDefault();
							event.stopPropagation();
							void form.handleSubmit();
						}}
					>
						{initialization?.status === "FAILED" && (
							<p
								className="mb-6 border-l-2 border-destructive pl-4 text-xs leading-6 text-destructive"
								role="alert"
							>
								The previous setup could not be completed. Review your selection
								and start again.
							</p>
						)}
						{initializeMutation.isError && !initializationConflict && (
							<p
								className="mb-6 border-l-2 border-destructive pl-4 text-xs leading-6 text-destructive"
								role="alert"
							>
								{getInitializationErrorMessage(initializeMutation.error)}
							</p>
						)}

						<form.Field name="displayName">
							{(field) => {
								const error =
									firstValidationMessage(field.state.meta.errors) ??
									(initializeMutation.error instanceof ApiError
										? initializeMutation.error.fieldErrors?.displayName
										: undefined);
								return (
									<div className="max-w-md">
										<Label htmlFor={field.name}>Display name (optional)</Label>
										<Input
											id={field.name}
											name={field.name}
											value={field.state.value}
											onBlur={field.handleBlur}
											onChange={(event) =>
												field.handleChange(event.target.value)
											}
											placeholder="How other tamers will know you"
											autoComplete="nickname"
											maxLength={32}
											disabled={initializeMutation.isPending}
											aria-invalid={Boolean(error)}
											aria-describedby={
												error ? "display-name-error" : "display-name-help"
											}
										/>
										{error ? (
											<p
												id="display-name-error"
												className="mt-2 text-xs text-destructive"
												role="alert"
											>
												{error}
											</p>
										) : (
											<p
												id="display-name-help"
												className="mt-2 text-[0.625rem] leading-5 text-muted-foreground"
											>
												3–32 characters. You can personalize it later.
											</p>
										)}
									</div>
								);
							}}
						</form.Field>

						<div className="mt-9">
							{catalogQuery.isPending ? (
								<p
									className="border-y py-10 text-xs text-muted-foreground"
									role="status"
								>
									Loading available starter species…
								</p>
							) : catalogQuery.isError ? (
								<section className="border-y py-8">
									<p className="text-sm text-destructive" role="alert">
										The starter catalog is unavailable.
									</p>
									<Button
										variant="outline"
										className="mt-5"
										disabled={catalogQuery.isFetching}
										onClick={() => void catalogQuery.refetch()}
									>
										<RotateCcw aria-hidden="true" />
										Retry catalog
									</Button>
								</section>
							) : catalogQuery.data.length === 0 ? (
								<p className="border-y py-8 text-sm text-muted-foreground">
									No starter species are currently available.
								</p>
							) : (
								<form.Field name="starterSpeciesId">
									{(field) => (
										<StarterField
											species={catalogQuery.data}
											value={field.state.value}
											disabled={initializeMutation.isPending}
											error={
												firstValidationMessage(field.state.meta.errors) ??
												(initializeMutation.error instanceof ApiError
													? initializeMutation.error.fieldErrors
															?.starterSpeciesIds
													: undefined)
											}
											onChange={field.handleChange}
											onBlur={field.handleBlur}
										/>
									)}
								</form.Field>
							)}
						</div>

						<div className="mt-8 flex flex-wrap items-center gap-5 border-t pt-6">
							<form.Subscribe selector={(state) => state.canSubmit}>
								{(canSubmit) => (
									<Button
										type="submit"
										size="lg"
										disabled={
											!canSubmit ||
											!catalogQuery.data?.length ||
											initializeMutation.isPending
										}
									>
										{initializeMutation.isPending
											? "Preparing your expedition…"
											: "Initialize game"}
									</Button>
								)}
							</form.Subscribe>
							{initializeMutation.isError && initializeMutation.variables && (
								<Button
									type="button"
									variant="outline"
									disabled={initializeMutation.isPending}
									onClick={() =>
										initializeMutation.mutate(initializeMutation.variables)
									}
								>
									Resume previous setup
								</Button>
							)}
							<p className="max-w-md text-[0.625rem] leading-5 text-muted-foreground">
								One starter, level 1, full HP. Your wallet starts with 0 coins.
							</p>
						</div>
					</form>
				)}
			</div>
		</main>
	);
}

interface OnboardingMessageProps {
	label: string;
	title: string;
	description?: string;
	onRetry?: () => void;
	isRetrying?: boolean;
}

function OnboardingMessage({
	label,
	title,
	description,
	onRetry,
	isRetrying = false,
}: OnboardingMessageProps) {
	return (
		<main className="mx-auto flex min-h-[calc(100svh-5rem)] w-full max-w-5xl items-center px-5 py-16 sm:px-10">
			<section>
				<p className="text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
					{label}
				</p>
				<h1 className="mt-6 text-4xl font-medium tracking-[-0.06em]">
					{title}
				</h1>
				{description && (
					<p className="mt-5 max-w-md text-xs leading-6 text-muted-foreground">
						{description}
					</p>
				)}
				{onRetry && (
					<Button
						variant="outline"
						className="mt-6"
						disabled={isRetrying}
						onClick={onRetry}
					>
						<RotateCcw aria-hidden="true" />
						{isRetrying ? "Retrying…" : "Retry profile"}
					</Button>
				)}
			</section>
		</main>
	);
}
