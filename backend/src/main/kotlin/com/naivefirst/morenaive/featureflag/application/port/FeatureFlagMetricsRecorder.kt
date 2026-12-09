package com.naivefirst.morenaive.featureflag.application.port

interface FeatureFlagMetricsRecorder {
    fun recordV2Success(flagKey: String)
    fun recordV2Failure(flagKey: String)
    fun clearRecentBuckets(flagKey: String, windowSeconds: Int)
}
