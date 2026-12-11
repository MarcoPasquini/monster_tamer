import type {
	AuthorizationTransactionStore,
	LocalSessionIndicator,
} from "@/features/auth/application/port/outbound/session-store";
import { authorizationTransactionSchema } from "@/features/auth/domain/model/authorization";

const TRANSACTION_KEY = "monster-tamer.auth.transaction";
const LOCAL_SESSION_KEY = "monster-tamer.keycloak-session";

export class BrowserAuthorizationTransactionStore
	implements AuthorizationTransactionStore
{
	get() {
		const value = sessionStorage.getItem(TRANSACTION_KEY);
		if (!value) {
			return null;
		}
		try {
			return authorizationTransactionSchema.parse(JSON.parse(value));
		} catch {
			this.clear();
			return null;
		}
	}

	save(transaction: Parameters<AuthorizationTransactionStore["save"]>[0]) {
		sessionStorage.setItem(TRANSACTION_KEY, JSON.stringify(transaction));
	}

	clear() {
		sessionStorage.removeItem(TRANSACTION_KEY);
	}
}

export class BrowserLocalSessionIndicator implements LocalSessionIndicator {
	has() {
		return localStorage.getItem(LOCAL_SESSION_KEY) === "active";
	}

	mark() {
		localStorage.setItem(LOCAL_SESSION_KEY, "active");
	}

	clear() {
		localStorage.removeItem(LOCAL_SESSION_KEY);
	}
}
