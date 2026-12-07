package com.naivefirst.morenaive.featureflag.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "데모 v2 장애 주입 설정 요청/응답")
data class FaultConfigDto(
    val failureRate: Double = 0.0,
    val latencyMs: Long = 0L,
)
