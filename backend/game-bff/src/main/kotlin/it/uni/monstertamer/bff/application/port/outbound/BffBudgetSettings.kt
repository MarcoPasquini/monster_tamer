package it.uni.monstertamer.bff.application.port.outbound

import java.time.Duration

interface BffBudgetSettings {
    fun callTimeout(): Duration
    fun overallBudget(): Duration
    fun safeGetMaxRetries(): Int
    fun upgradeQuoteConcurrency(): Int
    fun bootstrapHistoryLimit(): Int
    fun friendRequestsPreviewLimit(): Int
}
