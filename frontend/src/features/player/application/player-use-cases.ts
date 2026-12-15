import type {
	InitializeGameRequest,
	PlayerGateway,
} from "./port/outbound/player-gateway";

export function createPlayerUseCases(gateway: PlayerGateway) {
	return {
		getMyProfile: (accessToken: string) => gateway.getMyProfile(accessToken),
		getAvatars: (accessToken: string) => gateway.getAvatars(accessToken),
		updateMyProfile: gateway.updateMyProfile,
		searchPlayers: gateway.searchPlayers,
		getFriends: gateway.getFriends,
		sendFriendRequest: gateway.sendFriendRequest,
		acceptFriendRequest: gateway.acceptFriendRequest,
		declineFriendRequest: gateway.declineFriendRequest,
		cancelFriendRequest: gateway.cancelFriendRequest,
		removeFriend: gateway.removeFriend,
		getInitializationStatus: (accessToken: string) =>
			gateway.getInitializationStatus(accessToken),
		initializeGame: (request: InitializeGameRequest) =>
			gateway.initializeGame(request),
	};
}

export type PlayerUseCases = ReturnType<typeof createPlayerUseCases>;
