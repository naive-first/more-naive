package com.naivefirst.morenaive.featureflag.dto

import com.naivefirst.morenaive.featureflag.domain.WindowMetrics
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "피쳐플래그 슬라이딩 윈도우 v2 메트릭 응답")
data class FeatureFlagMetricsResponse(
    val flagKey: String,
    val windowSeconds: Int,
    val successCount: Long,
    val failureCount: Long,
    val totalCount: Long,
    val errorRate: Double,
) {
    companion object {
        fun from(metrics: WindowMetrics): FeatureFlagMetricsResponse = FeatureFlagMetricsResponse(
            flagKey = metrics.flagKey,
            windowSeconds = metrics.windowSeconds,
            successCount = metrics.successCount,
            failureCount = metrics.failureCount,
            totalCount = metrics.totalCount,
            errorRate = metrics.errorRate,
        )
    }
}
