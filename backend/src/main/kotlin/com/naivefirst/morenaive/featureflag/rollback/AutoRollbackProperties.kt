package com.naivefirst.morenaive.featureflag.rollback

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "feature-flag.auto-rollback")
data class AutoRollbackProperties(
    val minSampleSize: Long,
    val errorRateThreshold: Double,
)
