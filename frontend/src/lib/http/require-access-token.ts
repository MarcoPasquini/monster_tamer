import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import { ApiError } from "./api-error";

export async function requireAccessToken(auth: AuthUseCases): Promise<string> {
	const session = await auth.getValidSession();
	if (!session) {
		throw new ApiError(
			"Your field session is no longer available. Sign in again.",
			401,
			"AUTHENTICATION_REQUIRED",
		);
	}
	return session.accessToken;
}
