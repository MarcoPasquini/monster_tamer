import { z } from "zod";

export interface TokenSet {
	accessToken: string;
	refreshToken: string;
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

function decodeAccessTokenClaims(accessToken: string) {
	const encodedPayload = accessToken.split(".")[1];
	if (!encodedPayload) {
		throw new Error("The access token does not contain a payload.");
	}

	const normalized = encodedPayload.replace(/-/g, "+").replace(/_/g, "/");
	const payload = atob(
		normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="),
	);
	return accessTokenClaimsSchema.parse(JSON.parse(payload));
}

export function createAuthSession(
	tokens: TokenSet,
	now = Date.now(),
): AuthSession {
	const claims = decodeAccessTokenClaims(tokens.accessToken);
	return {
		...tokens,
		accountId: claims.sub,
		expiresAt: now + tokens.expiresIn * 1000,
		scopes: tokens.scope.split(" ").filter(Boolean),
	};
}
