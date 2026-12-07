package com.naivefirst.morenaive.featureflag.metrics

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "feature-flag.metrics")
data class FeatureFlagMetricsProperties(
    val windowSeconds: Int,
)
