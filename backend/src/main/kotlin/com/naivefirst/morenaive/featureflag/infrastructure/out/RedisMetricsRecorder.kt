package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.naivefirst.morenaive.featureflag.application.port.FeatureFlagMetricsRecorder
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration

@Component
class RedisMetricsRecorder(
    private val redisTemplate: StringRedisTemplate,
    private val clock: Clock,
) : FeatureFlagMetricsRecorder {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun recordV2Success(flagKey: String) {
        increment(flagKey, FIELD_SUCCESS)
    }

    override fun recordV2Failure(flagKey: String) {
        increment(flagKey, FIELD_FAILURE)
    }

    override fun clearRecentBuckets(flagKey: String, windowSeconds: Int) {
        try {
            val nowSec = clock.instant().epochSecond
            val startSec = nowSec - windowSeconds
            for (sec in startSec..nowSec) {
                redisTemplate.delete(bucketKey(flagKey, sec))
            }
        } catch (ex: Exception) {
            log.warn("Failed to clear recent metric buckets for flag={}: {}", flagKey, ex.message)
        }
    }

    private fun increment(flagKey: String, field: String) {
        try {
            val epochSec = clock.instant().epochSecond
            val key = bucketKey(flagKey, epochSec)
            redisTemplate.execute(
                INCREMENT_WITH_TTL_SCRIPT,
                listOf(key),
                field,
                DEFAULT_BUCKET_TTL.seconds.toString(),
            )
        } catch (ex: Exception) {
            // Fail-open: 메트릭 기록 실패가 비즈니스 요청을 실패시키지 않도록 방어
            log.warn("Failed to record v2 metric ({}) for flag={}: {}", field, flagKey, ex.message)
        }
    }

    companion object {
        const val FIELD_SUCCESS = "success"
        const val FIELD_FAILURE = "failure"
        val DEFAULT_BUCKET_TTL: Duration = Duration.ofSeconds(360)

        private val INCREMENT_WITH_TTL_SCRIPT = DefaultRedisScript<Long>(
            """
            local count = redis.call('HINCRBY', KEYS[1], ARGV[1], 1)
            if redis.call('TTL', KEYS[1]) < 0 then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2]))
            end
            return count
            """.trimIndent(),
            Long::class.java,
        )

        fun bucketKey(flagKey: String, epochSec: Long): String = "ff:metrics:{$flagKey}:sec:$epochSec"
    }
}
