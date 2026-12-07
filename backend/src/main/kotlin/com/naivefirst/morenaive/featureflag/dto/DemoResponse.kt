package com.naivefirst.morenaive.featureflag.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "데모 API 응답")
data class DemoResponse(
    val version: String,
    val servedAt: Instant,
)
