package com.naivefirst.morenaive.featureflag.domain

import java.time.Instant

data class FeatureFlagSnapshot(
    val flagKey: String,
    val rolloutPercentage: Int,
    val status: FlagStatus,
    val autoRollbackEnabled: Boolean,
    val errorRateThreshold: Double,
    val minSampleSize: Int,
    val windowSeconds: Int,
    val metricsResetAt: Instant,
    val version: Long,
)
