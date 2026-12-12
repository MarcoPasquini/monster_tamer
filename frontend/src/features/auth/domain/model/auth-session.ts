import { z } from "zod";
import { AuthError } from "@/features/auth/domain/exception/auth-error";

export interface TokenSet {
	accessToken: string;
	refreshToken: string;
	idToken: string;
	expiresIn: number;
	scope: string;
}

export interface AuthSession extends TokenSet {
	accountId: string;
	expiresAt: number;
	scopes: string[];
}

const accessTokenClaimsSchema = z.object({
	sub: z.string().uuid(),
});

const idTokenClaimsSchema = z.object({
	sub: z.string().uuid(),
	nonce: z.string().min(1).optional(),
});

function decodeClaims(token: string) {
	const encodedPayload = token.split(".")[1];
	if (!encodedPayload) {
		throw new Error("The token does not contain a payload.");
	}

	const normalized = encodedPayload.replace(/-/g, "+").replace(/_/g, "/");
	const payload = atob(
		normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="),
	);
	return JSON.parse(payload) as unknown;
}

export function createAuthSession(
	tokens: TokenSet,
	now = Date.now(),
	expectedNonce?: string,
): AuthSession {
	const accessClaims = accessTokenClaimsSchema.parse(
		decodeClaims(tokens.accessToken),
	);
	const idClaims = idTokenClaimsSchema.parse(decodeClaims(tokens.idToken));
	if (idClaims.sub !== accessClaims.sub) {
		throw new AuthError(
			"TOKEN_SUBJECT_MISMATCH",
			"The identity and access tokens belong to different subjects.",
		);
	}
	if (expectedNonce !== undefined && idClaims.nonce !== expectedNonce) {
		throw new AuthError(
			"INVALID_ID_TOKEN_NONCE",
			"The identity response could not be verified.",
		);
	}
	return {
		...tokens,
		accountId: accessClaims.sub,
		expiresAt: now + tokens.expiresIn * 1000,
		scopes: tokens.scope.split(" ").filter(Boolean),
	};
}
