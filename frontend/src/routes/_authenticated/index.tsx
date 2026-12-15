import { createFileRoute } from "@tanstack/react-router";
import { BaseCampPage } from "@/features/game/adapter/inbound/react/base-camp-page";

export const Route = createFileRoute("/_authenticated/")({
	component: BaseCampPage,
});
