package com.naivefirst.morenaive.featureflag.sync

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component

@Component
class FeatureFlagSync(
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) {
    fun onChanged(change: FeatureFlagChanged) {
        writeToRedis(change)
        applyToLocalCache(change)
        publish(change)
    }

    fun onMessage(payload: String) {
        val change = objectMapper.readValue(payload, FeatureFlagChanged::class.java)
        applyToLocalCache(change)
    }

    private fun writeToRedis(change: FeatureFlagChanged) {
        try {
            if (change.deleted) {
                featureFlagRedisCache.delete(change.flagKey)
            } else {
                featureFlagRedisCache.putIfNewer(toState(change))
            }
        } catch (exception: Exception) {
            log.warn("Redis write failed for flag={} version={}", change.flagKey, change.version, exception)
        }
    }

    private fun applyToLocalCache(change: FeatureFlagChanged) {
        if (change.deleted) {
            featureFlagLocalCache.evict(change.flagKey)
        } else {
            featureFlagLocalCache.putIfNewer(toState(change))
        }
    }

    private fun publish(change: FeatureFlagChanged) {
        try {
            redisTemplate.convertAndSend(CHANNEL, objectMapper.writeValueAsString(change))
        } catch (exception: Exception) {
            log.warn("Redis publish failed for flag={} version={}", change.flagKey, change.version, exception)
        }
    }

    private fun toState(change: FeatureFlagChanged): FeatureFlagState {
        return FeatureFlagState(change.flagKey, change.rolloutPercentage, change.version)
    }

    companion object {
        const val CHANNEL = "ff:changes"
        private val log = LoggerFactory.getLogger(FeatureFlagSync::class.java)
    }
}
