package com.naivefirst.morenaive.featureflag.api

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagEntity
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import com.naivefirst.morenaive.featureflag.rollback.WindowMetrics
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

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

@Schema(description = "피쳐플래그 수정 요청")
data class UpdateFeatureFlagRequest(
    val description: String? = null,
    val rolloutPercentage: Int? = null,
    val autoRollbackEnabled: Boolean? = null,
    val errorRateThreshold: Double? = null,
    val minSampleSize: Int? = null,
    val windowSeconds: Int? = null,
)

@Schema(description = "피쳐플래그 응답")
data class FeatureFlagResponse(
    val flagKey: String,
    val description: String,
    val rolloutPercentage: Int,
    val status: FlagStatus,
    val autoRollbackEnabled: Boolean,
    val errorRateThreshold: Double,
    val minSampleSize: Int,
    val windowSeconds: Int,
    val lastRollbackReason: String?,
    val lastRollbackAt: Instant?,
    val version: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(entity: FeatureFlagEntity): FeatureFlagResponse = FeatureFlagResponse(
            flagKey = entity.flagKey,
            description = entity.description,
            rolloutPercentage = entity.rolloutPercentage,
            status = entity.status,
            autoRollbackEnabled = entity.autoRollbackEnabled,
            errorRateThreshold = entity.errorRateThreshold,
            minSampleSize = entity.minSampleSize,
            windowSeconds = entity.windowSeconds,
            lastRollbackReason = entity.lastRollbackReason,
            lastRollbackAt = entity.lastRollbackAt,
            version = entity.version,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
        )
    }
}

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

@Schema(description = "데모 API 응답")
data class DemoResponse(
    val version: String,
    val servedAt: Instant,
)

@Schema(description = "데모 v2 장애 주입 설정 요청/응답")
data class FaultConfigDto(
    val failureRate: Double = 0.0,
    val latencyMs: Long = 0L,
)

@Schema(description = "피쳐플래그 오류 응답")
data class FeatureFlagErrorResponse(
    val message: String,
    val version: String? = null,
)
