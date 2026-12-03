import type { QueryClient } from "@tanstack/react-query";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";

export interface RouterContext {
	queryClient: QueryClient;
	auth: AuthUseCases;
}
