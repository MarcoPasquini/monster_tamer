import type {
	InitializeGameRequest,
	PlayerGateway,
} from "./port/outbound/player-gateway";

export function createPlayerUseCases(gateway: PlayerGateway) {
	return {
		getMyProfile: (accessToken: string) => gateway.getMyProfile(accessToken),
		getInitializationStatus: (accessToken: string) =>
			gateway.getInitializationStatus(accessToken),
		initializeGame: (request: InitializeGameRequest) =>
			gateway.initializeGame(request),
	};
}

export type PlayerUseCases = ReturnType<typeof createPlayerUseCases>;
