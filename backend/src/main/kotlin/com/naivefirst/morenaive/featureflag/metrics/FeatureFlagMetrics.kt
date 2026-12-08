package com.naivefirst.morenaive.featureflag.metrics

data class FeatureFlagMetrics(
    val flagKey: String,
    val windowSeconds: Int,
    val successCount: Long,
    val failureCount: Long,
) {
    val sampleCount: Long
        get() = successCount + failureCount

    val errorRate: Double
        get() = if (sampleCount == 0L) 0.0 else failureCount.toDouble() / sampleCount
}
