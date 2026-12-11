import type { AuthorizationRedirector } from "@/features/auth/application/port/outbound/authorization-ports";
import type { AuthorizationTransaction } from "@/features/auth/domain/model/authorization";

interface Config {
	baseUrl: string;
	realm: string;
	clientId: string;
	redirectUri: string;
	logoutRedirectUri: string;
	scope: string;
}

export class BrowserAuthorizationRedirector implements AuthorizationRedirector {
	constructor(private readonly config: Config) {}

	redirect(transaction: AuthorizationTransaction, silent = false) {
		const url = this.endpoint("auth");
		const parameters = new URLSearchParams({
			response_type: "code",
			client_id: this.config.clientId,
			redirect_uri: this.config.redirectUri,
			state: transaction.state,
			nonce: transaction.nonce,
			scope: this.config.scope,
			code_challenge: transaction.challenge,
			code_challenge_method: "S256",
		});
		if (silent) {
			parameters.set("prompt", "none");
		}
		url.search = parameters.toString();
		window.location.assign(url);
	}

	logout(idToken?: string) {
		const url = this.endpoint("logout");
		const parameters = new URLSearchParams({
			client_id: this.config.clientId,
			post_logout_redirect_uri: this.config.logoutRedirectUri,
		});
		if (idToken) {
			parameters.set("id_token_hint", idToken);
		}
		url.search = parameters.toString();
		window.location.assign(url);
	}

	private endpoint(action: "auth" | "logout") {
		return new URL(
			`${this.config.baseUrl}/realms/${this.config.realm}/protocol/openid-connect/${action}`,
			window.location.origin,
		);
	}
}
