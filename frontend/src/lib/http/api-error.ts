export class ApiError extends Error {
	constructor(
		message: string,
		public readonly status?: number,
		public readonly code = "REQUEST_FAILED",
		public readonly fieldErrors?: Record<string, string>,
		public readonly correlationId?: string,
	) {
		super(message);
		this.name = "ApiError";
	}
}
