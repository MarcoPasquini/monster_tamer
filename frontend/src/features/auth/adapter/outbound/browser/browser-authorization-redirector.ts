import type { AuthorizationRedirector } from "@/features/auth/application/port/outbound/authorization-ports";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";

interface Config {
	baseUrl: string;
	clientId: string;
	redirectUri: string;
	scope: string;
}

export class BrowserAuthorizationRedirector implements AuthorizationRedirector {
	constructor(private readonly config: Config) {}

	redirect(transaction: AuthorizationTransaction) {
		const url = new URL(
			`${this.config.baseUrl}/oauth2/authorize`,
			window.location.origin,
		);
		url.search = new URLSearchParams({
			response_type: "code",
			client_id: this.config.clientId,
			redirect_uri: this.config.redirectUri,
			state: transaction.state,
			scope: this.config.scope,
			code_challenge: transaction.challenge,
			code_challenge_method: "S256",
		}).toString();
		window.location.assign(url);
	}
}
