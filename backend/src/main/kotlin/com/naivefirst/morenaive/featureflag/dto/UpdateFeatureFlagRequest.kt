package com.naivefirst.morenaive.featureflag.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "피쳐플래그 수정 요청")
data class UpdateFeatureFlagRequest(
    val description: String? = null,
    val rolloutPercentage: Int? = null,
    val autoRollbackEnabled: Boolean? = null,
    val errorRateThreshold: Double? = null,
    val minSampleSize: Int? = null,
    val windowSeconds: Int? = null,
)
