package com.naivefirst.morenaive.featureflag.web

import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetrics

data class FeatureFlagMetricsResponse(
    val flagKey: String,
    val windowSeconds: Int,
    val successCount: Long,
    val failureCount: Long,
    val errorRate: Double,
) {
    companion object {
        fun from(metrics: FeatureFlagMetrics): FeatureFlagMetricsResponse {
            return FeatureFlagMetricsResponse(metrics.flagKey, metrics.windowSeconds, metrics.successCount, metrics.failureCount, metrics.errorRate)
        }
    }
}
