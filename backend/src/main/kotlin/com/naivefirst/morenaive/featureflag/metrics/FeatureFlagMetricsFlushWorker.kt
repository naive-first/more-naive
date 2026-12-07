package com.naivefirst.morenaive.featureflag.metrics

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class FeatureFlagMetricsFlushWorker(
    private val featureFlagMetricsRecorder: FeatureFlagMetricsRecorder,
) {
    @Scheduled(fixedRate = 1000)
    fun flush() {
        featureFlagMetricsRecorder.flush()
    }
}
