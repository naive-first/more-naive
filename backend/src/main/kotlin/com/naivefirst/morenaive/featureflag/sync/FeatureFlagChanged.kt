package com.naivefirst.morenaive.featureflag.sync

data class FeatureFlagChanged(
    val flagKey: String,
    val rolloutPercentage: Int,
    val version: Long,
    val deleted: Boolean = false,
) {
    companion object {
        fun deleted(flagKey: String): FeatureFlagChanged {
            return FeatureFlagChanged(flagKey, rolloutPercentage = 0, version = 0, deleted = true)
        }
    }
}
