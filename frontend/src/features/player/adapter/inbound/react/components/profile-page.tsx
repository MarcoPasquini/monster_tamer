import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Navigate } from "@tanstack/react-router";
import { Check, Save } from "lucide-react";
import { useState } from "react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { FriendsPanel } from "@/features/player/adapter/inbound/react/components/friends-panel";
import { PlayerAvatar } from "@/features/player/adapter/inbound/react/components/player-avatar";
import { getPlayerErrorMessage } from "@/features/player/adapter/inbound/react/player-error-message";
import {
	playerAvatarsQueryOptions,
	playerProfileQueryOptions,
} from "@/features/player/adapter/inbound/react/player-queries";
import { playerUseCases } from "@/features/player/config/player";
import type { PlayerProfile } from "@/features/player/domain/model/player-profile";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

export function ProfilePage() {
	const { useCases } = useAuth();
	const profileQuery = useQuery(playerProfileQueryOptions(useCases));
	const avatarsQuery = useQuery(playerAvatarsQueryOptions(useCases));

	if (profileQuery.isPending) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]" role="status">
					Loading your player profile…
				</h1>
			</main>
		);
	}
	if (profileQuery.isError) {
		return (
			<main className="px-5 py-16 sm:px-10">
				<h1 className="text-3xl tracking-[-0.05em]">Profile unavailable</h1>
				<SectionError
					title="Your player profile could not be loaded."
					isRetrying={profileQuery.isFetching}
					onRetry={() => void profileQuery.refetch()}
				/>
			</main>
		);
	}
	if (!profileQuery.data.initialized) {
		return <Navigate to="/onboarding" replace />;
	}

	return (
		<main className="mx-auto w-full max-w-[1800px] px-4 pb-14 sm:px-8 lg:px-12">
			<section className="grid border-x border-b lg:grid-cols-[1fr_18rem]">
				<div className="px-5 py-10 sm:px-8 sm:py-12 lg:px-10 lg:py-14">
					<p className="text-[0.5625rem] tracking-[0.17em] text-muted-foreground uppercase">
						Tamer identity / Personal record
					</p>
					<h1 className="mt-7 text-[clamp(3rem,7vw,6.5rem)] leading-[0.88] font-medium tracking-[-0.075em] uppercase">
						Your
						<br />
						<span className="text-muted-foreground">Profile.</span>
					</h1>
					<p className="mt-7 max-w-lg text-xs leading-6 text-muted-foreground">
						Manage how other tamers see you, set your local time zone, and stay
						connected with friends.
					</p>
				</div>
				<div className="flex items-center gap-5 border-t px-5 py-6 sm:px-8 lg:flex-col lg:items-start lg:justify-center lg:border-t-0 lg:border-l lg:px-8 lg:py-10">
					<PlayerAvatar
						avatar={profileQuery.data.avatar}
						name={profileQuery.data.displayName ?? "Player"}
						className="size-24"
					/>
					<div>
						<p className="text-sm font-semibold uppercase">
							{profileQuery.data.displayName ?? "Field Tamer"}
						</p>
						<p className="mt-2 text-[0.5625rem] text-muted-foreground uppercase">
							@{profileQuery.data.username ?? "unknown"}
						</p>
					</div>
				</div>
			</section>

			<ProfileSettings
				key={profileQuery.data.version}
				profile={profileQuery.data}
			/>
			{avatarsQuery.isError && (
				<div className="border-x border-b px-5 sm:px-8 lg:px-10">
					<SectionError
						title="Avatar choices could not be loaded. Your other settings can still be saved."
						isRetrying={avatarsQuery.isFetching}
						onRetry={() => void avatarsQuery.refetch()}
					/>
				</div>
			)}
			<FriendsPanel />
		</main>
	);
}

function ProfileSettings({ profile }: { profile: PlayerProfile }) {
	const { useCases } = useAuth();
	const avatarsQuery = useQuery(playerAvatarsQueryOptions(useCases));
	const queryClient = useQueryClient();
	const [displayName, setDisplayName] = useState(profile.displayName ?? "");
	const [avatarId, setAvatarId] = useState<string | null>(
		profile.avatar?.id ?? null,
	);
	const [timezone, setTimezone] = useState(profile.timezone);
	const [validationError, setValidationError] = useState<string | null>(null);
	const updateMutation = useMutation({
		mutationFn: async () => {
			const normalizedName = displayName.trim();
			const normalizedTimezone = timezone.trim();
			if (normalizedName.length < 3 || normalizedName.length > 32) {
				throw new Error(
					"Display name must contain between 3 and 32 characters.",
				);
			}
			if (!normalizedTimezone) {
				throw new Error(
					"Enter a valid IANA time zone, such as Europe/Rome or UTC.",
				);
			}
			return playerUseCases.updateMyProfile(
				await requireAccessToken(useCases),
				{
					displayName: normalizedName,
					avatarId,
					timezone: normalizedTimezone,
					expectedVersion: profile.version,
				},
			);
		},
		onSuccess: async (updatedProfile) => {
			setValidationError(null);
			queryClient.setQueryData(gameQueryKeys.playerProfile, updatedProfile);
			await queryClient.invalidateQueries({
				queryKey: gameQueryKeys.playerProfile,
			});
		},
		onError: (error) => setValidationError(getPlayerErrorMessage(error)),
	});

	return (
		<section
			className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
			aria-labelledby="profile-settings-title"
		>
			<div className="border-b pb-5">
				<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
					Public identity / Preferences
				</p>
				<h2
					id="profile-settings-title"
					className="mt-2 text-2xl tracking-[-0.05em] uppercase"
				>
					Profile settings
				</h2>
			</div>
			<form
				className="grid gap-8 pt-7 lg:grid-cols-[1fr_1.3fr]"
				onSubmit={(event) => {
					event.preventDefault();
					updateMutation.mutate();
				}}
			>
				<div className="space-y-5">
					<div>
						<Label htmlFor="profile-display-name">Display name</Label>
						<Input
							id="profile-display-name"
							value={displayName}
							onChange={(event) => setDisplayName(event.target.value)}
							minLength={3}
							maxLength={32}
							required
							className="mt-2"
						/>
						<p className="mt-2 text-[0.5625rem] text-muted-foreground">
							3–32 characters. Visible to other players.
						</p>
					</div>
					<div>
						<Label htmlFor="profile-username">Username</Label>
						<Input
							id="profile-username"
							value={profile.username ?? ""}
							readOnly
							disabled
							className="mt-2"
						/>
						<p className="mt-2 text-[0.5625rem] text-muted-foreground">
							Managed by your sign-in account.
						</p>
					</div>
					<div>
						<Label htmlFor="profile-timezone">Time zone</Label>
						<Input
							id="profile-timezone"
							value={timezone}
							onChange={(event) => setTimezone(event.target.value)}
							placeholder="Europe/Rome"
							required
							className="mt-2"
						/>
						<p className="mt-2 text-[0.5625rem] text-muted-foreground">
							Use an IANA identifier such as UTC or Europe/Rome.
						</p>
					</div>
				</div>
				<fieldset>
					<legend className="text-[0.625rem] font-medium">Avatar</legend>
					<div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-4">
						{avatarsQuery.isPending ? (
							<p
								className="col-span-full py-6 text-xs text-muted-foreground"
								role="status"
							>
								Loading avatar choices…
							</p>
						) : (
							avatarsQuery.data?.map((avatar) => (
								<label
									key={avatar.id}
									className={`cursor-pointer border p-3 text-center focus-within:ring-1 focus-within:ring-ring ${avatarId === avatar.id ? "border-foreground bg-secondary" : "border-border"}`}
								>
									<input
										type="radio"
										name="avatar"
										value={avatar.id}
										checked={avatarId === avatar.id}
										onChange={() => setAvatarId(avatar.id)}
										className="sr-only"
									/>
									<img
										src={avatar.imageUrl}
										alt=""
										className="mx-auto size-16 object-cover"
									/>
									<span className="mt-2 block text-[0.5625rem] uppercase">
										{avatar.name}
									</span>
								</label>
							))
						)}
					</div>
					<Button
						type="button"
						variant="ghost"
						size="sm"
						className="mt-3"
						disabled={avatarId === null}
						onClick={() => setAvatarId(null)}
					>
						Remove avatar
					</Button>
				</fieldset>
				<div className="lg:col-span-2">
					<Button type="submit" disabled={updateMutation.isPending}>
						{updateMutation.isPending ? (
							"Saving profile…"
						) : (
							<>
								<Save aria-hidden="true" />
								Save profile
							</>
						)}
					</Button>
					{updateMutation.isSuccess && !validationError && (
						<p
							className="mt-4 flex items-center gap-2 text-xs text-success"
							role="status"
						>
							<Check className="size-4" aria-hidden="true" />
							Profile saved.
						</p>
					)}
					{validationError && (
						<p className="mt-4 text-xs leading-5 text-destructive" role="alert">
							{validationError}
						</p>
					)}
				</div>
			</form>
		</section>
	);
}
