import {
	oauthErrorResponseSchema,
	problemDetailsSchema,
} from "@/features/auth/adapter/outbound/http/dto/auth-dto";
import { AuthError } from "@/features/auth/domain/exception/auth-error";

export type Fetcher = (
	input: RequestInfo | URL,
	init?: RequestInit,
) => Promise<Response>;

export async function authRequest(
	fetcher: Fetcher,
	baseUrl: string,
	path: string,
	init: RequestInit,
): Promise<Response> {
	let response: Response;
	try {
		response = await fetcher(`${baseUrl}${path}`, {
			...init,
			cache: "no-store",
			credentials: "include",
			headers: {
				Accept: "application/json",
				"X-Correlation-ID": crypto.randomUUID(),
				...init.headers,
			},
		});
	} catch {
		throw new AuthError(
			"NETWORK_ERROR",
			"The identity service is unreachable. Check your connection and try again.",
		);
	}

	if (response.ok) {
		return response;
	}

	const body: unknown = await response.json().catch(() => null);
	const oauthError = oauthErrorResponseSchema.safeParse(body);
	if (oauthError.success) {
		throw new AuthError(
			oauthError.data.error.toUpperCase(),
			oauthError.data.error_description ?? "The authorization request failed.",
			response.status,
		);
	}

	const problem = problemDetailsSchema.safeParse(body);
	throw new AuthError(
		problem.data?.code ?? "REQUEST_FAILED",
		problem.data?.detail ??
			problem.data?.title ??
			"The request could not be completed.",
		response.status,
		problem.data?.fieldErrors,
	);
}
