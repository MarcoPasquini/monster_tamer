import type {
	GameInitialization,
	InitializationSubmission,
	InitializeGameResult,
	PlayerProfile,
} from "@/features/player/domain/model/player-profile";

export interface InitializeGameRequest {
	accessToken: string;
	submission: InitializationSubmission;
}

export interface PlayerGateway {
	getMyProfile(accessToken: string): Promise<PlayerProfile>;
	getInitializationStatus(accessToken: string): Promise<GameInitialization>;
	initializeGame(request: InitializeGameRequest): Promise<InitializeGameResult>;
}
