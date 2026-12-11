import type { AuthorizationTransactionGenerator } from "@/features/auth/application/port/outbound/authorization-ports";
import { authorizationTransactionSchema } from "@/features/auth/domain/model/authorization";

function base64Url(bytes: Uint8Array): string {
	let binary = "";
	for (const byte of bytes) {
		binary += String.fromCharCode(byte);
	}
	return btoa(binary)
		.replace(/\+/g, "-")
		.replace(/\//g, "_")
		.replace(/=+$/g, "");
}

function randomValue(byteLength: number): string {
	const bytes = crypto.getRandomValues(new Uint8Array(byteLength));
	return base64Url(bytes);
}

export class PkceAuthorizationTransactionGenerator
	implements AuthorizationTransactionGenerator
{
	async create(returnTo: string) {
		const verifier = randomValue(64);
		const digest = await crypto.subtle.digest(
			"SHA-256",
			new TextEncoder().encode(verifier),
		);
		return authorizationTransactionSchema.parse({
			state: randomValue(32),
			nonce: randomValue(32),
			verifier,
			challenge: base64Url(new Uint8Array(digest)),
			returnTo,
			createdAt: Date.now(),
		});
	}
}
