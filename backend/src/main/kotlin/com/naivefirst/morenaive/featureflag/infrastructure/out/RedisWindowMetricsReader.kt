package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.naivefirst.morenaive.featureflag.domain.WindowMetrics
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Instant

@Component
class RedisWindowMetricsReader(
    private val redisTemplate: StringRedisTemplate,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun readWindow(flagKey: String, windowSeconds: Int, metricsResetAt: Instant): WindowMetrics {
        val nowSec = clock.instant().epochSecond
        val startSec = computeStartEpochSecond(nowSec, windowSeconds, metricsResetAt)
        if (startSec > nowSec) {
            return WindowMetrics.of(flagKey, windowSeconds, 0L, 0L)
        }

        var successSum = 0L
        var failureSum = 0L
        val hashOps = redisTemplate.opsForHash<String, String>()

        for (sec in startSec..nowSec) {
            try {
                val entries = hashOps.entries(RedisMetricsRecorder.bucketKey(flagKey, sec))
                successSum += entries[RedisMetricsRecorder.FIELD_SUCCESS]?.toLongOrNull() ?: 0L
                failureSum += entries[RedisMetricsRecorder.FIELD_FAILURE]?.toLongOrNull() ?: 0L
            } catch (ex: Exception) {
                log.warn("Failed to read metrics bucket flag={} sec={}: {}", flagKey, sec, ex.message)
                return WindowMetrics.of(flagKey, windowSeconds, successSum, failureSum)
            }
        }
        return WindowMetrics.of(flagKey, windowSeconds, successSum, failureSum)
    }

    internal fun computeStartEpochSecond(nowEpochSec: Long, windowSeconds: Int, metricsResetAt: Instant): Long {
        val windowStart = nowEpochSec - windowSeconds + 1
        val resetStart = if (metricsResetAt.nano > 0) {
            metricsResetAt.epochSecond + 1
        } else {
            metricsResetAt.epochSecond
        }
        return maxOf(windowStart, resetStart)
    }
}
