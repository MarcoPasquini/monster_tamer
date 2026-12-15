import { create } from "zustand";

export interface PendingSettlementRef {
	encounterId: string;
	teamMonsterIds: string[];
}

interface PendingSettlementStoreState {
	pending: PendingSettlementRef | null;
	track: (ref: PendingSettlementRef) => void;
	clear: (encounterId: string) => void;
}

export const usePendingSettlementStore = create<PendingSettlementStoreState>(
	(set) => ({
		pending: null,
		track: (ref) =>
			set((state) => {
				if (state.pending?.encounterId === ref.encounterId) {
					return state;
				}
				return { pending: ref };
			}),
		clear: (encounterId) =>
			set((state) =>
				state.pending?.encounterId === encounterId ? { pending: null } : state,
			),
	}),
);
