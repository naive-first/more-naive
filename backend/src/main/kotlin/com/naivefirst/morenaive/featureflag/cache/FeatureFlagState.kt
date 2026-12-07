package com.naivefirst.morenaive.featureflag.cache

data class FeatureFlagState(
    val flagKey: String,
    val rolloutPercentage: Int,
    val version: Long,
)
