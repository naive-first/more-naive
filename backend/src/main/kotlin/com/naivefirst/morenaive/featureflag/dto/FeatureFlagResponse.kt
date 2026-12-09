package com.naivefirst.morenaive.featureflag.dto

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagEntity
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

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
