package com.naivefirst.morenaive.featureflag.metrics

data class FeatureFlagBucketCount(
    val epochSecond: Long,
    val successCount: Long,
    val failureCount: Long,
)
