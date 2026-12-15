import { createPlayerHttpGateway } from "@/features/player/adapter/outbound/http/player-http-gateway";
import { createPlayerUseCases } from "@/features/player/application/player-use-cases";

export const playerUseCases = createPlayerUseCases(createPlayerHttpGateway());
