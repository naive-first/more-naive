package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.infrastructure.out.ConfigEventAction
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagConfigEvent
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagLocalCache
import org.slf4j.LoggerFactory
import org.springframework.data.redis.connection.Message
import org.springframework.data.redis.connection.MessageListener
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets

@Component
class FeatureFlagPubSubSubscriber(
    private val localCache: FeatureFlagLocalCache,
    private val objectMapper: ObjectMapper,
) : MessageListener {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun onMessage(message: Message, pattern: ByteArray?) {
        try {
            val body = String(message.body, StandardCharsets.UTF_8)
            val event = objectMapper.readValue(body, FeatureFlagConfigEvent::class.java)
            when (event.action) {
                ConfigEventAction.UPSERT -> {
                    val snapshot = event.snapshot
                    if (snapshot != null) {
                        localCache.putIfNewer(snapshot)
                    } else {
                        localCache.invalidate(event.flagKey)
                    }
                }
                ConfigEventAction.DELETE -> {
                    localCache.invalidate(event.flagKey)
                }
            }
        } catch (ex: Exception) {
            log.warn("Failed to process FeatureFlag Pub/Sub message: {}", ex.message)
        }
    }
}
