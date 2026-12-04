package it.uni.monstertamer.catalog.application.port.outbound

import it.uni.monstertamer.catalog.domain.policy.TypeEffectivenessMatrix

interface TypeEffectivenessRepository {
    fun loadMatrix(): TypeEffectivenessMatrix
}
