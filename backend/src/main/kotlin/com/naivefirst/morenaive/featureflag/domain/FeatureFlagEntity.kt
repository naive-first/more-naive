package com.naivefirst.morenaive.featureflag.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "feature_flags")
open class FeatureFlagEntity(
    @Id
    @Column(name = "flag_key", length = 100, nullable = false)
    var flagKey: String,

    @Column(name = "description", nullable = false, columnDefinition = "text")
    var description: String = "",

    @Column(name = "rollout_percentage", nullable = false)
    var rolloutPercentage: Int,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    var status: FlagStatus = FlagStatus.ACTIVE,

    @Column(name = "auto_rollback_enabled", nullable = false)
    var autoRollbackEnabled: Boolean = true,

    @Column(name = "error_rate_threshold", nullable = false)
    var errorRateThreshold: Double = 0.20,

    @Column(name = "min_sample_size", nullable = false)
    var minSampleSize: Int = 20,

    @Column(name = "window_seconds", nullable = false)
    var windowSeconds: Int = 10,

    @Column(name = "last_rollback_reason", columnDefinition = "text")
    var lastRollbackReason: String? = null,

    @Column(name = "last_rollback_at")
    var lastRollbackAt: Instant? = null,

    @Column(name = "metrics_reset_at", nullable = false)
    var metricsResetAt: Instant = Instant.now(),

    @Column(name = "version", nullable = false)
    var version: Long = 1L,

    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now(),
) {
    fun toSnapshot(): FeatureFlagSnapshot = FeatureFlagSnapshot(
        flagKey = flagKey,
        rolloutPercentage = rolloutPercentage,
        status = status,
        autoRollbackEnabled = autoRollbackEnabled,
        errorRateThreshold = errorRateThreshold,
        minSampleSize = minSampleSize,
        windowSeconds = windowSeconds,
        metricsResetAt = metricsResetAt,
        version = version,
    )
}
