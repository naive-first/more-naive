package com.naivefirst.morenaive.featureflag.web

import com.naivefirst.morenaive.featureflag.internal.FeatureFlag
import java.time.Instant

data class FeatureFlagResponse(
    val flagKey: String,
    val rolloutPercentage: Int,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(featureFlag: FeatureFlag): FeatureFlagResponse {
            return FeatureFlagResponse(
                flagKey = featureFlag.flagKey,
                rolloutPercentage = featureFlag.rolloutPercentage,
                version = requireNotNull(featureFlag.version),
                createdAt = featureFlag.createdAt,
                updatedAt = featureFlag.updatedAt,
            )
        }
    }
}
