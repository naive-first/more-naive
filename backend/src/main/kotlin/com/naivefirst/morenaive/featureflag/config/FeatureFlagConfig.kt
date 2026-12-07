package com.naivefirst.morenaive.featureflag.config

import com.naivefirst.morenaive.featureflag.infrastructure.`in`.FeatureFlagPubSubSubscriber
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import org.springframework.scheduling.annotation.EnableScheduling
import java.time.Clock

@Configuration
@EnableScheduling
@EnableConfigurationProperties(FeatureFlagProperties::class)
class FeatureFlagConfig {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun featureFlagClock(): Clock = Clock.systemUTC()

    @Bean
    @ConditionalOnProperty(
        prefix = "feature-flag.pubsub",
        name = ["enabled"],
        havingValue = "true",
        matchIfMissing = true,
    )
    fun featureFlagRedisMessageListenerContainer(
        connectionFactory: RedisConnectionFactory,
        subscriber: FeatureFlagPubSubSubscriber,
        properties: FeatureFlagProperties,
    ): RedisMessageListenerContainer {
        val container = RedisMessageListenerContainer()
        container.setConnectionFactory(connectionFactory)
        container.addMessageListener(subscriber, ChannelTopic(properties.pubsub.channel))
        container.setErrorHandler { ex ->
            log.warn("Redis Pub/Sub listener error (will rely on L1 TTL fallback): {}", ex.message)
        }
        return container
    }
}
