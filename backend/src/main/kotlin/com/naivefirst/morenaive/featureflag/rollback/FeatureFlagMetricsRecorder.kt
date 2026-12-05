package com.naivefirst.morenaive.featureflag.rollback

interface FeatureFlagMetricsRecorder {
    fun recordV2Success(flagKey: String)
    fun recordV2Failure(flagKey: String)
}
