import { AuthError } from "@/features/auth/domain/exception/auth-error";

const messages: Record<string, string> = {
	USERNAME_ALREADY_EXISTS:
		"That username is already registered. Try another one.",
	INVALID_CREDENTIALS: "Username or password is incorrect.",
	INVALID_GRANT: "This session is no longer valid. Sign in again.",
	ACCESS_DENIED:
		"Access was not granted. Return to sign in when you are ready.",
	NETWORK_ERROR:
		"The identity service is unreachable. Check your connection and try again.",
};

export function getAuthErrorMessage(error: unknown) {
	if (error instanceof AuthError) {
		return messages[error.code] ?? error.message;
	}
	if (error instanceof Error) {
		return error.message;
	}
	return "The request could not be completed. Try again.";
}
