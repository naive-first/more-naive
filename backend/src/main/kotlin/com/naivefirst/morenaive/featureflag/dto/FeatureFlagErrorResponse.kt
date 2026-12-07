package com.naivefirst.morenaive.featureflag.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "피쳐플래그 오류 응답")
data class FeatureFlagErrorResponse(
    val message: String,
    val version: String? = null,
)
