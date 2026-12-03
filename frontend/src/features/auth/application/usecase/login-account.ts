import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import type { LocalSessionIndicator } from "@/features/auth/application/port/outbound/session-store";
import type { createBeginAuthorizationUseCase } from "@/features/auth/application/usecase/begin-authorization";
import {
	type LoginCommand,
	loginCommandSchema,
} from "@/features/auth/domain/model/credentials";

interface Dependencies {
	gateway: AuthGateway;
	localSession: LocalSessionIndicator;
	beginAuthorization: ReturnType<typeof createBeginAuthorizationUseCase>;
}

export function createLoginAccountUseCase({
	gateway,
	localSession,
	beginAuthorization,
}: Dependencies) {
	return async (command: LoginCommand, returnTo = "/") => {
		const validCommand = loginCommandSchema.parse(command);
		await gateway.login(validCommand);
		localSession.mark();
		await beginAuthorization(returnTo);
	};
}
