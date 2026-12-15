import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { z } from "zod";
import { CollectionPage } from "@/features/collection/adapter/inbound/react/components/collection-page";

const collectionSearchSchema = z.object({
	monsterId: z.string().optional().catch(undefined),
});

export const Route = createFileRoute("/_authenticated/collection")({
	validateSearch: collectionSearchSchema,
	component: CollectionRoute,
});

function CollectionRoute() {
	const { monsterId } = Route.useSearch();
	const navigate = useNavigate();

	return (
		<CollectionPage
			selectedMonsterId={monsterId ?? null}
			onSelect={(selectedMonsterId) =>
				void navigate({
					to: "/collection",
					search: { monsterId: selectedMonsterId },
					replace: true,
				})
			}
			onClose={() =>
				void navigate({
					to: "/collection",
					search: { monsterId: undefined },
					replace: true,
				})
			}
		/>
	);
}
