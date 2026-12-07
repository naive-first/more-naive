package com.naivefirst.morenaive.featureflag.metrics

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap

@Component
class FeatureFlagMetricsRecorder(
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis,
    private val clock: Clock,
) {
    private val pendingCounts = ConcurrentHashMap<Bucket, Counts>()

    fun recordSuccess(key: FeatureFlagKey) {
        pendingCounts.merge(currentBucket(key), Counts(successCount = 1, failureCount = 0), Counts::plus)
    }

    fun recordFailure(key: FeatureFlagKey) {
        pendingCounts.merge(currentBucket(key), Counts(successCount = 0, failureCount = 1), Counts::plus)
    }

    fun flush() {
        for (bucket in pendingCounts.keys) {
            val counts = pendingCounts.remove(bucket) ?: continue
            try {
                featureFlagMetricsRedis.increment(bucket.flagKey, bucket.epochSecond, counts.successCount, counts.failureCount)
            } catch (exception: Exception) {
                log.warn("Metrics flush failed, dropping flag={} second={} counts={}", bucket.flagKey, bucket.epochSecond, counts, exception)
            }
        }
    }

    @PreDestroy
    fun flushOnShutdown() {
        flush()
    }

    private fun currentBucket(key: FeatureFlagKey): Bucket {
        return Bucket(key.key, clock.instant().epochSecond)
    }

    private data class Bucket(val flagKey: String, val epochSecond: Long)

    private data class Counts(val successCount: Long, val failureCount: Long) {
        operator fun plus(other: Counts): Counts {
            return Counts(successCount + other.successCount, failureCount + other.failureCount)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(FeatureFlagMetricsRecorder::class.java)
    }
}
