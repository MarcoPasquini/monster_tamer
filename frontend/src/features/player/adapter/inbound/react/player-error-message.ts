import { ApiError } from "@/lib/http/api-error";

export function getPlayerErrorMessage(error: unknown) {
	if (!(error instanceof ApiError)) {
		return "The request could not be completed. Check your connection and try again.";
	}
	switch (error.code) {
		case "PROFILE_VERSION_CONFLICT":
			return "Your profile changed in another session. Reload it before saving again.";
		case "INVALID_AVATAR":
			return "That avatar is no longer available. Choose another one.";
		case "FRIEND_REQUEST_ALREADY_EXISTS":
			return "A friend request between these players is already pending.";
		case "ALREADY_FRIENDS":
			return "You are already friends with this player.";
		case "CANNOT_FRIEND_SELF":
			return "You cannot send a friend request to yourself.";
		case "PLAYER_NOT_FOUND":
			return "That player could not be found or has not started playing yet.";
		case "FRIENDSHIP_NOT_FOUND":
		case "FRIEND_REQUEST_NOT_PENDING":
			return "This friend request is no longer available. Refresh the list.";
		default:
			return error.message;
	}
}
