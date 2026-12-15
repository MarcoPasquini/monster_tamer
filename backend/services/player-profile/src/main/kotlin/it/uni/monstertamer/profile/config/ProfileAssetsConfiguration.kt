package it.uni.monstertamer.profile.config

import io.smallrye.config.ConfigMapping

@ConfigMapping(prefix = "profile.assets")
interface ProfileAssetsConfiguration {
    fun baseUrl(): String
}
