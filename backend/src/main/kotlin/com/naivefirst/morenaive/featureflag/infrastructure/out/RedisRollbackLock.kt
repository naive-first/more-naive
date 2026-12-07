package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.UUID

@Component
class RedisRollbackLock(
    private val redisTemplate: StringRedisTemplate,
    private val properties: FeatureFlagProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun tryAcquire(flagKey: String): String? {
        val token = UUID.randomUUID().toString()
        return try {
            val acquired = redisTemplate.opsForValue().setIfAbsent(
                lockKey(flagKey),
                token,
                Duration.ofMillis(properties.rollback.lockTtlMs),
            )
            if (acquired == true) token else null
        } catch (ex: Exception) {
            log.warn("Failed to acquire rollback lock for flag={}: {}", flagKey, ex.message)
            null
        }
    }

    fun release(flagKey: String, token: String) {
        try {
            redisTemplate.execute(RELEASE_SCRIPT, listOf(lockKey(flagKey)), token)
        } catch (ex: Exception) {
            log.warn("Failed to release rollback lock for flag={}: {}", flagKey, ex.message)
        }
    }

    companion object {
        private val RELEASE_SCRIPT = DefaultRedisScript<Long>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long::class.java,
        )

        fun lockKey(flagKey: String): String = "ff:lock:rollback:{$flagKey}"
    }
}
