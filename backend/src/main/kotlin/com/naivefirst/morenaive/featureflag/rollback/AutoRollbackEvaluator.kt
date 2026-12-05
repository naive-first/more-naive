package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot
import org.springframework.stereotype.Component
import java.util.Locale

data class RollbackDecision(
    val shouldRollback: Boolean,
    val reason: String? = null,
)

@Component
class AutoRollbackEvaluator {
    fun evaluate(flag: FeatureFlagSnapshot, metrics: WindowMetrics): RollbackDecision {
        if (!flag.autoRollbackEnabled) {
            return RollbackDecision(false)
        }
        if (flag.rolloutPercentage <= 0) {
            return RollbackDecision(false)
        }
        if (metrics.totalCount < flag.minSampleSize) {
            return RollbackDecision(false)
        }
        if (metrics.errorRate >= flag.errorRateThreshold) {
            val formattedRate = String.format(Locale.US, "%.2f%%", metrics.errorRate * 100.0)
            val formattedThreshold = String.format(Locale.US, "%.2f%%", flag.errorRateThreshold * 100.0)
            return RollbackDecision(
                shouldRollback = true,
                reason = "v2 error rate $formattedRate (${metrics.failureCount}/${metrics.totalCount}) >= threshold $formattedThreshold within ${metrics.windowSeconds}s",
            )
        }
        return RollbackDecision(false)
    }
}
