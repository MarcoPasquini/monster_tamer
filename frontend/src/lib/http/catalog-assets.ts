export function resolveCatalogAssetUrl(
	assetUrl: string,
	proxy: boolean,
): string {
	if (!proxy) {
		return assetUrl;
	}
	const url = new URL(assetUrl);
	if (!url.pathname.startsWith("/api/v1/catalog/assets/")) {
		return assetUrl;
	}
	return `${url.pathname}${url.search}`;
}
