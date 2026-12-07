package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetrics
import org.springframework.stereotype.Component

@Component
class AutoRollbackPolicy(
    private val autoRollbackProperties: AutoRollbackProperties,
) {
    fun shouldRollBack(metrics: FeatureFlagMetrics): Boolean {
        val hasEnoughSamples = metrics.sampleCount >= autoRollbackProperties.minSampleSize
        val exceedsErrorRate = metrics.errorRate >= autoRollbackProperties.errorRateThreshold
        return hasEnoughSamples && exceedsErrorRate
    }
}
