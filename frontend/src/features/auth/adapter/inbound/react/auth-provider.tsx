import {
	createContext,
	type ReactNode,
	useContext,
	useMemo,
	useSyncExternalStore,
} from "react";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import type { AuthSession } from "@/features/auth/domain/model/auth-session";

interface AuthContextValue {
	session: AuthSession | null;
	useCases: AuthUseCases;
}

const AuthContext = createContext<AuthContextValue | null>(null);

interface AuthProviderProps {
	children: ReactNode;
	useCases: AuthUseCases;
}

export function AuthProvider({ children, useCases }: AuthProviderProps) {
	const session = useSyncExternalStore(
		useCases.subscribe,
		useCases.getSession,
		() => null,
	);
	const value = useMemo(() => ({ session, useCases }), [session, useCases]);
	return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
	const context = useContext(AuthContext);
	if (!context) {
		throw new Error("useAuth must be used inside AuthProvider.");
	}
	return context;
}
