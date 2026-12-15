export const initializationStatuses = [
	"NOT_STARTED",
	"PENDING",
	"STARTER_GRANTED",
	"WALLET_INITIALIZED",
	"COMPLETED",
	"FAILED",
] as const;

export type InitializationStatus = (typeof initializationStatuses)[number];

export interface AvatarOption {
	id: string;
	code: string;
	name: string;
	imageKey: string;
	imageUrl: string;
}

export interface PublicPlayerSummary {
	playerId: string;
	username: string | null;
	displayName: string | null;
	avatar: AvatarOption | null;
}

export interface PlayerProfile {
	playerId: string;
	username: string | null;
	displayName: string | null;
	avatar: AvatarOption | null;
	timezone: string;
	initialized: boolean;
	initializationStatus: InitializationStatus;
	initializedAt: string | null;
	version: number;
	createdAt: string | null;
	updatedAt: string | null;
}

export interface UpdateProfileSubmission {
	displayName: string;
	avatarId: string | null;
	timezone: string;
	expectedVersion: number;
}

export interface PlayerSearchItem {
	player: PublicPlayerSummary;
	relationshipStatus: "NONE" | "PENDING_SENT" | "PENDING_RECEIVED" | "FRIENDS";
	friendshipId: string | null;
}

export interface PlayerSearchResult {
	query: string;
	players: PlayerSearchItem[];
	totalCount: number;
}

export interface FriendshipItem {
	friendshipId: string;
	status: "PENDING" | "ACCEPTED";
	requesterId: string;
	addresseeId: string;
	otherPlayer: PublicPlayerSummary;
	createdAt: string;
	updatedAt: string;
	acceptedAt: string | null;
}

export interface FriendsOverview {
	friends: FriendshipItem[];
	receivedRequests: FriendshipItem[];
	sentRequests: FriendshipItem[];
}

export interface GrantedStarter {
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: string;
	level: number;
	currentHp: number;
	maxHp: number;
}

export interface GameInitialization {
	operationId: string | null;
	status: InitializationStatus;
	initialized: boolean;
	starterSpeciesIds: string[];
	grantedStarters: GrantedStarter[];
	walletBalanceCoins: number | null;
	attemptCount: number;
	failureCode: string | null;
	failureReason: string | null;
}

export interface InitializeGameResult {
	operationId: string;
	replayed: boolean;
	profile: PlayerProfile;
	grantedStarters: GrantedStarter[];
	walletBalanceCoins: number;
}

export interface InitializationFormValues {
	displayName: string;
	starterSpeciesId: string;
}

export interface InitializationSubmission {
	idempotencyKey: string;
	starterSpeciesId: string;
	displayName?: string;
}

export function isInitializationInProgress(status: InitializationStatus) {
	return ["PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED"].includes(status);
}

export function getProfileDestination(
	profile: PlayerProfile,
	currentPath: string,
): "/onboarding" | "/" | null {
	if (!profile.initialized && currentPath !== "/onboarding") {
		return "/onboarding";
	}
	if (profile.initialized && currentPath === "/onboarding") {
		return "/";
	}
	return null;
}

export function createInitializationSubmission(
	values: InitializationFormValues,
	idempotencyKey: string = crypto.randomUUID(),
): InitializationSubmission {
	return {
		idempotencyKey,
		starterSpeciesId: values.starterSpeciesId,
		...(values.displayName.trim()
			? { displayName: values.displayName.trim() }
			: {}),
	};
}
