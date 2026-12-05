package com.naivefirst.morenaive.featureflag.rollback

data class WindowMetrics(
    val flagKey: String,
    val windowSeconds: Int,
    val successCount: Long,
    val failureCount: Long,
    val totalCount: Long,
    val errorRate: Double,
) {
    companion object {
        fun of(flagKey: String, windowSeconds: Int, successCount: Long, failureCount: Long): WindowMetrics {
            val total = successCount + failureCount
            val errorRate = if (total == 0L) 0.0 else failureCount.toDouble() / total.toDouble()
            return WindowMetrics(
                flagKey = flagKey,
                windowSeconds = windowSeconds,
                successCount = successCount,
                failureCount = failureCount,
                totalCount = total,
                errorRate = errorRate,
            )
        }
    }
}
