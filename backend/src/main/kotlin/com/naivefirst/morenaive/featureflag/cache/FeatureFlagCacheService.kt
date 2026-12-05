package com.naivefirst.morenaive.featureflag.cache

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagRepository
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service
import java.time.Duration
import java.util.concurrent.ThreadLocalRandom

@Service
class FeatureFlagCacheService(
    private val localCache: FeatureFlagLocalCache,
    private val redisTemplate: StringRedisTemplate,
    private val repository: FeatureFlagRepository,
    private val objectMapper: ObjectMapper,
    private val properties: FeatureFlagProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun getFlag(flagKey: String): FeatureFlagSnapshot? =
        localCache.getOrLoad(flagKey) {
            readFromL2(flagKey) ?: readFromDbAndPopulateL2(flagKey)
        }

    fun updateAndBroadcast(snapshot: FeatureFlagSnapshot) {
        writeToL2(snapshot)
        localCache.putIfNewer(snapshot)
        publishEvent(
            FeatureFlagConfigEvent(
                flagKey = snapshot.flagKey,
                version = snapshot.version,
                action = ConfigEventAction.UPSERT,
                snapshot = snapshot,
            ),
        )
    }

    fun deleteAndBroadcast(flagKey: String, version: Long) {
        try {
            redisTemplate.delete(l2Key(flagKey))
        } catch (ex: Exception) {
            log.warn("Failed to delete L2 cache key for flag={}: {}", flagKey, ex.message)
        }
        localCache.invalidate(flagKey)
        publishEvent(
            FeatureFlagConfigEvent(
                flagKey = flagKey,
                version = version,
                action = ConfigEventAction.DELETE,
                snapshot = null,
            ),
        )
    }

    private fun readFromL2(flagKey: String): FeatureFlagSnapshot? {
        return try {
            val raw = redisTemplate.opsForValue().get(l2Key(flagKey)) ?: return null
            objectMapper.readValue(raw, FeatureFlagSnapshot::class.java)
        } catch (ex: Exception) {
            log.warn("Failed to read L2 cache for flag={} (fallback to DB): {}", flagKey, ex.message)
            null
        }
    }

    private fun readFromDbAndPopulateL2(flagKey: String): FeatureFlagSnapshot? {
        val snapshot = repository.findById(flagKey).orElse(null)?.toSnapshot() ?: return null
        writeToL2(snapshot)
        return snapshot
    }

    private fun writeToL2(snapshot: FeatureFlagSnapshot) {
        try {
            val payload = objectMapper.writeValueAsString(snapshot)
            val jitter = if (properties.cache.l2JitterSeconds > 0) {
                ThreadLocalRandom.current().nextLong(properties.cache.l2JitterSeconds + 1)
            } else {
                0L
            }
            val ttl = Duration.ofSeconds(properties.cache.l2TtlSeconds + jitter)
            redisTemplate.opsForValue().set(l2Key(snapshot.flagKey), payload, ttl)
        } catch (ex: Exception) {
            log.warn("Failed to write L2 cache for flag={}: {}", snapshot.flagKey, ex.message)
        }
    }

    private fun publishEvent(event: FeatureFlagConfigEvent) {
        try {
            val payload = objectMapper.writeValueAsString(event)
            redisTemplate.convertAndSend(properties.pubsub.channel, payload)
        } catch (ex: Exception) {
            log.warn("Failed to publish Pub/Sub event for flag={}: {}", event.flagKey, ex.message)
        }
    }

    companion object {
        fun l2Key(flagKey: String): String = "ff:config:$flagKey"
    }
}
