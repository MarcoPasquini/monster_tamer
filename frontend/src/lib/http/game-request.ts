import type { z } from "zod";
import { ApiError } from "./api-error";
import { problemDetailsSchema } from "./problem-details";

export type Fetcher = (
	input: RequestInfo | URL,
	init?: RequestInit,
) => Promise<Response>;

interface GameRequestConfig<T> {
	accessToken: string;
	path: string;
	schema: z.ZodType<T>;
	method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
	body?: unknown;
	headers?: HeadersInit;
	baseUrl?: string;
	fetcher?: Fetcher;
}

export async function gameRequest<T>({
	accessToken,
	path,
	schema,
	method = "GET",
	body,
	headers,
	baseUrl = import.meta.env.VITE_API_BASE_URL ?? "",
	fetcher = fetch,
}: GameRequestConfig<T>): Promise<T> {
	const normalizedBaseUrl = baseUrl.replace(/\/$/, "");
	let response: Response;
	try {
		response = await fetcher(`${normalizedBaseUrl}${path}`, {
			method,
			cache: "no-store",
			headers: {
				Accept: "application/json",
				Authorization: `Bearer ${accessToken}`,
				"X-Correlation-ID": crypto.randomUUID(),
				...(body === undefined ? {} : { "Content-Type": "application/json" }),
				...headers,
			},
			...(body === undefined ? {} : { body: JSON.stringify(body) }),
		});
	} catch {
		throw new ApiError(
			"The game service is unreachable. Check your connection and try again.",
			undefined,
			"NETWORK_ERROR",
		);
	}

	if (!response.ok) {
		const responseBody: unknown = await response.json().catch(() => null);
		const problem = problemDetailsSchema.safeParse(responseBody);
		throw new ApiError(
			problem.data?.detail ??
				problem.data?.title ??
				"The request could not be completed.",
			response.status,
			problem.data?.code,
			problem.data?.fieldErrors,
			problem.data?.correlationId,
		);
	}

	if (response.status === 204) {
		return schema.parse(undefined);
	}

	const responseBody: unknown = await response.json();
	return schema.parse(responseBody);
}
