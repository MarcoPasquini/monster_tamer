import type {
	AvatarOption,
	FriendsOverview,
	GameInitialization,
	InitializationSubmission,
	InitializeGameResult,
	PlayerProfile,
	PlayerSearchResult,
	UpdateProfileSubmission,
} from "@/features/player/domain/model/player-profile";

export interface InitializeGameRequest {
	accessToken: string;
	submission: InitializationSubmission;
}

export interface PlayerGateway {
	getMyProfile(accessToken: string): Promise<PlayerProfile>;
	getAvatars(accessToken: string): Promise<AvatarOption[]>;
	updateMyProfile(
		accessToken: string,
		submission: UpdateProfileSubmission,
	): Promise<PlayerProfile>;
	searchPlayers(
		accessToken: string,
		query: string,
	): Promise<PlayerSearchResult>;
	getFriends(accessToken: string): Promise<FriendsOverview>;
	sendFriendRequest(accessToken: string, targetPlayerId: string): Promise<void>;
	acceptFriendRequest(accessToken: string, friendshipId: string): Promise<void>;
	declineFriendRequest(
		accessToken: string,
		friendshipId: string,
	): Promise<void>;
	cancelFriendRequest(accessToken: string, friendshipId: string): Promise<void>;
	removeFriend(accessToken: string, friendPlayerId: string): Promise<void>;
	getInitializationStatus(accessToken: string): Promise<GameInitialization>;
	initializeGame(request: InitializeGameRequest): Promise<InitializeGameResult>;
}
