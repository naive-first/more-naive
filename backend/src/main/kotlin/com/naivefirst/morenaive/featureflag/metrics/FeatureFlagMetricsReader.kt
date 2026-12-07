package com.naivefirst.morenaive.featureflag.metrics

import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Instant

@Component
class FeatureFlagMetricsReader(
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis,
    private val featureFlagMetricsProperties: FeatureFlagMetricsProperties,
    private val clock: Clock,
) {
    fun read(flagKey: String, updatedAt: Instant): FeatureFlagMetrics {
        val windowSeconds = featureFlagMetricsProperties.windowSeconds
        val epochSeconds = countedEpochSeconds(windowSeconds, updatedAt)
        if (epochSeconds.isEmpty()) {
            return FeatureFlagMetrics(flagKey, windowSeconds, 0, 0)
        }
        val bucketCounts = featureFlagMetricsRedis.read(flagKey, epochSeconds)
        return FeatureFlagMetrics(
            flagKey = flagKey,
            windowSeconds = windowSeconds,
            successCount = bucketCounts.sumOf { it.successCount },
            failureCount = bucketCounts.sumOf { it.failureCount },
        )
    }

    private fun countedEpochSeconds(windowSeconds: Int, updatedAt: Instant): List<Long> {
        val currentEpochSecond = clock.instant().epochSecond
        val firstEpochSecond = maxOf(currentEpochSecond - windowSeconds, updatedAt.epochSecond + 1)
        return (firstEpochSecond until currentEpochSecond).toList()
    }
}
