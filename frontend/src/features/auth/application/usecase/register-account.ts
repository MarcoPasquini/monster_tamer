import type { AuthGateway } from "@/features/auth/application/port/outbound/auth-gateway";
import {
	type RegisterAccountCommand,
	registerAccountCommandSchema,
} from "@/features/auth/domain/model/credentials";

export function createRegisterAccountUseCase(gateway: AuthGateway) {
	return async (command: RegisterAccountCommand) => {
		const validCommand = registerAccountCommandSchema.parse(command);
		return gateway.register(validCommand);
	};
}
