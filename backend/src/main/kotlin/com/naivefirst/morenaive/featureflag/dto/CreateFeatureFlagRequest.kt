package com.naivefirst.morenaive.featureflag.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "피쳐플래그 생성 요청")
data class CreateFeatureFlagRequest(
    val flagKey: String,
    val description: String = "",
    val rolloutPercentage: Int,
    val autoRollbackEnabled: Boolean = true,
    val errorRateThreshold: Double = 0.20,
    val minSampleSize: Int = 20,
    val windowSeconds: Int = 10,
)
