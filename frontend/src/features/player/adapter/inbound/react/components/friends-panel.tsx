import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Search, UserPlus } from "lucide-react";
import { type ReactNode, useState } from "react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { PlayerAvatar } from "@/features/player/adapter/inbound/react/components/player-avatar";
import { getPlayerErrorMessage } from "@/features/player/adapter/inbound/react/player-error-message";
import {
	friendsQueryOptions,
	playerSearchQueryOptions,
} from "@/features/player/adapter/inbound/react/player-queries";
import { playerUseCases } from "@/features/player/config/player";
import type {
	FriendshipItem,
	PublicPlayerSummary,
} from "@/features/player/domain/model/player-profile";
import { requireAccessToken } from "@/lib/http/require-access-token";
import { gameQueryKeys } from "@/lib/query-keys";

type FriendAction =
	| { type: "send"; playerId: string }
	| { type: "accept" | "decline" | "cancel"; friendshipId: string }
	| { type: "remove"; playerId: string };

export function FriendsPanel() {
	const { useCases } = useAuth();
	const queryClient = useQueryClient();
	const [searchInput, setSearchInput] = useState("");
	const [submittedQuery, setSubmittedQuery] = useState("");
	const friendsQuery = useQuery(friendsQueryOptions(useCases));
	const searchQuery = useQuery(
		playerSearchQueryOptions(useCases, submittedQuery),
	);
	const actionMutation = useMutation({
		mutationFn: async (action: FriendAction) => {
			const accessToken = await requireAccessToken(useCases);
			switch (action.type) {
				case "send":
					return playerUseCases.sendFriendRequest(accessToken, action.playerId);
				case "accept":
					return playerUseCases.acceptFriendRequest(
						accessToken,
						action.friendshipId,
					);
				case "decline":
					return playerUseCases.declineFriendRequest(
						accessToken,
						action.friendshipId,
					);
				case "cancel":
					return playerUseCases.cancelFriendRequest(
						accessToken,
						action.friendshipId,
					);
				case "remove":
					return playerUseCases.removeFriend(accessToken, action.playerId);
			}
		},
		onSuccess: async () => {
			await Promise.all([
				queryClient.invalidateQueries({ queryKey: gameQueryKeys.friends }),
				queryClient.invalidateQueries({ queryKey: ["player", "search"] }),
			]);
		},
	});

	return (
		<section
			className="border-x border-b px-5 py-8 sm:px-8 lg:px-10"
			aria-labelledby="friends-title"
		>
			<div className="flex flex-wrap items-end justify-between gap-4 border-b pb-5">
				<div>
					<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
						Tamer network / Connections
					</p>
					<h2
						id="friends-title"
						className="mt-2 text-2xl tracking-[-0.05em] uppercase"
					>
						Friends
					</h2>
				</div>
				{friendsQuery.data && (
					<p className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
						{friendsQuery.data.friends.length} connected ·{" "}
						{friendsQuery.data.receivedRequests.length} requests
					</p>
				)}
			</div>
			<div className="grid gap-10 pt-7 lg:grid-cols-2">
				<div>
					<h3 className="text-[0.625rem] tracking-[0.12em] uppercase">
						Find players
					</h3>
					<form
						className="mt-4 flex items-end gap-2"
						onSubmit={(event) => {
							event.preventDefault();
							const query = searchInput.trim();
							if (query.length >= 2 && query.length <= 32) {
								setSubmittedQuery(query);
								actionMutation.reset();
							}
						}}
					>
						<div className="min-w-0 flex-1">
							<Label htmlFor="player-search">Search by username</Label>
							<Input
								id="player-search"
								value={searchInput}
								onChange={(event) => setSearchInput(event.target.value)}
								minLength={2}
								maxLength={32}
								required
								placeholder="At least 2 characters"
								className="mt-2"
							/>
						</div>
						<Button
							type="submit"
							size="icon"
							aria-label="Search players"
							disabled={actionMutation.isPending}
						>
							<Search aria-hidden="true" />
						</Button>
					</form>
					{searchInput.trim().length > 0 && searchInput.trim().length < 2 && (
						<p className="mt-2 text-xs text-muted-foreground">
							Enter at least 2 characters.
						</p>
					)}
					<div className="mt-5">
						{searchQuery.isPending && submittedQuery ? (
							<p className="py-5 text-xs text-muted-foreground" role="status">
								Searching initialized players…
							</p>
						) : searchQuery.isError ? (
							<SectionError
								title="Player search is unavailable."
								isRetrying={searchQuery.isFetching}
								onRetry={() => void searchQuery.refetch()}
							/>
						) : searchQuery.data ? (
							searchQuery.data.players.length === 0 ? (
								<p className="border-y py-6 text-xs text-muted-foreground">
									No initialized players match “{submittedQuery}”.
								</p>
							) : (
								<ul className="divide-y border-y">
									{searchQuery.data.players.map((item) => (
										<li
											key={item.player.playerId}
											className="flex flex-wrap items-center gap-3 py-4"
										>
											<PlayerIdentity player={item.player} />
											<div className="ml-auto">
												{item.relationshipStatus === "NONE" ? (
													<Button
														size="sm"
														variant="outline"
														disabled={actionMutation.isPending}
														onClick={() =>
															actionMutation.mutate({
																type: "send",
																playerId: item.player.playerId,
															})
														}
													>
														<UserPlus aria-hidden="true" />
														Add friend
													</Button>
												) : item.relationshipStatus === "PENDING_SENT" &&
													item.friendshipId ? (
													<Button
														size="sm"
														variant="ghost"
														disabled={actionMutation.isPending}
														onClick={() => {
															if (item.friendshipId) {
																actionMutation.mutate({
																	type: "cancel",
																	friendshipId: item.friendshipId,
																});
															}
														}}
													>
														Cancel request
													</Button>
												) : item.relationshipStatus === "PENDING_RECEIVED" &&
													item.friendshipId ? (
													<Button
														size="sm"
														disabled={actionMutation.isPending}
														onClick={() => {
															if (item.friendshipId) {
																actionMutation.mutate({
																	type: "accept",
																	friendshipId: item.friendshipId,
																});
															}
														}}
													>
														Accept request
													</Button>
												) : (
													<span className="text-[0.5625rem] text-success uppercase">
														Friends
													</span>
												)}
											</div>
										</li>
									))}
								</ul>
							)
						) : (
							<p className="border-y py-6 text-xs leading-5 text-muted-foreground">
								Search for other initialized players by their account username.
							</p>
						)}
					</div>
					{actionMutation.isError && (
						<p className="mt-4 text-xs leading-5 text-destructive" role="alert">
							{getPlayerErrorMessage(actionMutation.error)}
						</p>
					)}
					{actionMutation.isSuccess && (
						<p className="mt-4 text-xs text-success" role="status">
							Friend list updated.
						</p>
					)}
				</div>
				<div>
					{friendsQuery.isPending ? (
						<p className="py-10 text-xs text-muted-foreground" role="status">
							Loading your friends and requests…
						</p>
					) : friendsQuery.isError ? (
						<SectionError
							title="Your friend list could not be loaded."
							isRetrying={friendsQuery.isFetching}
							onRetry={() => void friendsQuery.refetch()}
						/>
					) : (
						<div className="space-y-7">
							<RequestSection
								title="Received requests"
								items={friendsQuery.data.receivedRequests}
								emptyText="No received requests."
								actions={(item) => (
									<div className="flex gap-2">
										<Button
											size="sm"
											disabled={actionMutation.isPending}
											onClick={() =>
												actionMutation.mutate({
													type: "accept",
													friendshipId: item.friendshipId,
												})
											}
										>
											Accept
										</Button>
										<Button
											size="sm"
											variant="outline"
											disabled={actionMutation.isPending}
											onClick={() =>
												actionMutation.mutate({
													type: "decline",
													friendshipId: item.friendshipId,
												})
											}
										>
											Decline
										</Button>
									</div>
								)}
							/>
							<RequestSection
								title="Sent requests"
								items={friendsQuery.data.sentRequests}
								emptyText="No sent requests."
								actions={(item) => (
									<Button
										size="sm"
										variant="ghost"
										disabled={actionMutation.isPending}
										onClick={() =>
											actionMutation.mutate({
												type: "cancel",
												friendshipId: item.friendshipId,
											})
										}
									>
										Cancel
									</Button>
								)}
							/>
							<RequestSection
								title="Your friends"
								items={friendsQuery.data.friends}
								emptyText="No friends yet. Search for a player to connect."
								actions={(item) => (
									<Button
										size="sm"
										variant="ghost"
										disabled={actionMutation.isPending}
										onClick={() =>
											actionMutation.mutate({
												type: "remove",
												playerId: item.otherPlayer.playerId,
											})
										}
									>
										Remove
									</Button>
								)}
							/>
						</div>
					)}
				</div>
			</div>
		</section>
	);
}

function PlayerIdentity({ player }: { player: PublicPlayerSummary }) {
	return (
		<div className="flex min-w-0 items-center gap-3">
			<PlayerAvatar
				avatar={player.avatar}
				name={player.displayName ?? player.username ?? "Player"}
			/>
			<div className="min-w-0">
				<p className="truncate text-xs font-semibold uppercase">
					{player.displayName ?? "Field Tamer"}
				</p>
				<p className="mt-1 truncate text-[0.5625rem] text-muted-foreground">
					@{player.username ?? "unknown"}
				</p>
			</div>
		</div>
	);
}

function RequestSection({
	title,
	items,
	emptyText,
	actions,
}: {
	title: string;
	items: FriendshipItem[];
	emptyText: string;
	actions: (item: FriendshipItem) => ReactNode;
}) {
	return (
		<section>
			<h3 className="text-[0.625rem] tracking-[0.12em] uppercase">
				{title} / {items.length}
			</h3>
			{items.length === 0 ? (
				<p className="mt-3 border-y py-5 text-xs text-muted-foreground">
					{emptyText}
				</p>
			) : (
				<ul className="mt-3 divide-y border-y">
					{items.map((item) => (
						<li
							key={item.friendshipId}
							className="flex flex-wrap items-center gap-3 py-4"
						>
							<PlayerIdentity player={item.otherPlayer} />
							<div className="ml-auto">{actions(item)}</div>
						</li>
					))}
				</ul>
			)}
		</section>
	);
}
