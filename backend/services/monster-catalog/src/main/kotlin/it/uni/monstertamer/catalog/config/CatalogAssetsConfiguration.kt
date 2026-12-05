package it.uni.monstertamer.catalog.config

import io.smallrye.config.ConfigMapping

@ConfigMapping(prefix = "catalog.assets")
interface CatalogAssetsConfiguration {
    fun baseUrl(): String
}
