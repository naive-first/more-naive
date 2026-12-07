package com.naivefirst.morenaive.featureflag.sync

import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.data.redis.connection.MessageListener
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class FeatureFlagSubscriber(
    private val redisConnectionFactory: RedisConnectionFactory,
    private val featureFlagSync: FeatureFlagSync,
) {
    @Volatile
    private var listenerContainer: RedisMessageListenerContainer? = null

    @Volatile
    private var isClosed = false

    @EventListener(ApplicationReadyEvent::class)
    fun subscribeInBackground() {
        Thread.ofVirtual().name("feature-flag-subscriber").start { subscribeUntilConnected() }
    }

    @PreDestroy
    fun close() {
        isClosed = true
        listenerContainer?.destroy()
    }

    private fun subscribeUntilConnected() {
        while (!isClosed) {
            val newContainer = createListenerContainer()
            try {
                newContainer.start()
                listenerContainer = newContainer
                log.info("Subscribed to Redis channel {}", FeatureFlagSync.CHANNEL)
                return
            } catch (exception: Exception) {
                newContainer.destroy()
                log.warn("Redis subscription failed, retrying in {}", RETRY_INTERVAL, exception)
                Thread.sleep(RETRY_INTERVAL)
            }
        }
    }

    private fun createListenerContainer(): RedisMessageListenerContainer {
        val newContainer = RedisMessageListenerContainer()
        newContainer.setConnectionFactory(redisConnectionFactory)
        val listener = MessageListener { message, _ -> featureFlagSync.onMessage(String(message.body)) }
        newContainer.addMessageListener(listener, ChannelTopic(FeatureFlagSync.CHANNEL))
        newContainer.afterPropertiesSet()
        return newContainer
    }

    companion object {
        private val RETRY_INTERVAL: Duration = Duration.ofSeconds(5)
        private val log = LoggerFactory.getLogger(FeatureFlagSubscriber::class.java)
    }
}
