package com.naivefirst.morenaive.featureflag.metrics

import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class FeatureFlagMetricsRedis(
    private val redisTemplate: StringRedisTemplate,
) {
    fun increment(flagKey: String, epochSecond: Long, successCount: Long, failureCount: Long) {
        redisTemplate.execute(
            INCREMENT_SCRIPT,
            listOf(bucketKey(flagKey, epochSecond)),
            successCount.toString(),
            failureCount.toString(),
            TTL.seconds.toString(),
        )
    }

    fun read(flagKey: String, epochSeconds: List<Long>): List<FeatureFlagBucketCount> {
        if (epochSeconds.isEmpty()) {
            return emptyList()
        }
        val bucketKeys = epochSeconds.map { epochSecond -> bucketKey(flagKey, epochSecond) }
        val counts = redisTemplate.execute(READ_SCRIPT, bucketKeys).map { count -> (count as Number).toLong() }
        return epochSeconds.mapIndexed { index, epochSecond ->
            FeatureFlagBucketCount(epochSecond, counts[index * 2], counts[index * 2 + 1])
        }
    }

    companion object {
        private val TTL: Duration = Duration.ofSeconds(30)
        private const val SUCCESS_FIELD = "success"
        private const val FAILURE_FIELD = "failure"

        private val INCREMENT_SCRIPT: RedisScript<Long> = RedisScript.of(
            """
            redis.call('HINCRBY', KEYS[1], '$SUCCESS_FIELD', ARGV[1])
            redis.call('HINCRBY', KEYS[1], '$FAILURE_FIELD', ARGV[2])
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return 1
            """.trimIndent(),
            Long::class.java,
        )

        private val READ_SCRIPT: RedisScript<List<*>> = RedisScript.of(
            """
            local counts = {}
            for index, key in ipairs(KEYS) do
                local values = redis.call('HMGET', key, '$SUCCESS_FIELD', '$FAILURE_FIELD')
                counts[index * 2 - 1] = tonumber(values[1]) or 0
                counts[index * 2] = tonumber(values[2]) or 0
            end
            return counts
            """.trimIndent(),
            List::class.java,
        )

        fun bucketKey(flagKey: String, epochSecond: Long): String {
            return "ff:metrics:{$flagKey}:sec:$epochSecond"
        }
    }
}
