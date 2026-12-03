import type { TokenStore } from "@/features/auth/application/port/outbound/session-store";
import type { AuthSession } from "@/features/auth/domain/model/auth-session";

export class MemoryTokenStore implements TokenStore {
	private session: AuthSession | null = null;
	private readonly listeners = new Set<() => void>();

	get() {
		return this.session;
	}

	save(session: AuthSession) {
		this.session = session;
		this.notify();
	}

	clear() {
		this.session = null;
		this.notify();
	}

	subscribe = (listener: () => void) => {
		this.listeners.add(listener);
		return () => this.listeners.delete(listener);
	};

	private notify() {
		for (const listener of this.listeners) {
			listener();
		}
	}
}
