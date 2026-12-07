package com.naivefirst.morenaive.featureflag.cache

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class FeatureFlagRedisCache(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) {
    private val hashOperations = redisTemplate.opsForHash<String, String>()

    fun find(flagKey: String): FeatureFlagState? {
        val json = hashOperations.get(HASH_KEY, flagKey) ?: return null
        return objectMapper.readValue(json, FeatureFlagState::class.java)
    }

    fun putIfAbsent(state: FeatureFlagState): Boolean {
        val json = objectMapper.writeValueAsString(state)
        val result = redisTemplate.execute(PUT_IF_ABSENT_SCRIPT, listOf(HASH_KEY), state.flagKey, json, TTL_SECONDS)
        return result == 1L
    }

    fun putIfNewer(state: FeatureFlagState): Boolean {
        val json = objectMapper.writeValueAsString(state)
        val result = redisTemplate.execute(PUT_IF_NEWER_SCRIPT, listOf(HASH_KEY), state.flagKey, json, TTL_SECONDS, state.version.toString())
        return result == 1L
    }

    fun delete(flagKey: String) {
        hashOperations.delete(HASH_KEY, flagKey)
    }

    companion object {
        const val HASH_KEY = "ff:flags"
        val TTL: Duration = Duration.ofSeconds(60)
        private val TTL_SECONDS = TTL.seconds.toString()

        private val PUT_IF_ABSENT_SCRIPT: RedisScript<Long> = RedisScript.of(
            """
            if redis.call('HSETNX', KEYS[1], ARGV[1], ARGV[2]) == 0 then
                return 0
            end
            redis.call('HEXPIRE', KEYS[1], ARGV[3], 'FIELDS', 1, ARGV[1])
            return 1
            """.trimIndent(),
            Long::class.java,
        )

        private val PUT_IF_NEWER_SCRIPT: RedisScript<Long> = RedisScript.of(
            """
            local current = redis.call('HGET', KEYS[1], ARGV[1])
            if current and tonumber(cjson.decode(current).version) >= tonumber(ARGV[4]) then
                return 0
            end
            redis.call('HSET', KEYS[1], ARGV[1], ARGV[2])
            redis.call('HEXPIRE', KEYS[1], ARGV[3], 'FIELDS', 1, ARGV[1])
            return 1
            """.trimIndent(),
            Long::class.java,
        )
    }
}
