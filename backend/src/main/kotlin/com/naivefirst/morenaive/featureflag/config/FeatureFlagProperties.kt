package com.naivefirst.morenaive.featureflag.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "feature-flag")
data class FeatureFlagProperties(
    val defaultFlagKey: String = "demo-v2-rollout",
    val cache: CacheProperties = CacheProperties(),
    val pubsub: PubSubProperties = PubSubProperties(),
    val rollback: RollbackProperties = RollbackProperties(),
) {
    data class CacheProperties(
        val l1TtlSeconds: Long = 30,
        val l1MaxSize: Long = 1000,
        val l2TtlSeconds: Long = 60,
        val l2JitterSeconds: Long = 10,
    )

    data class PubSubProperties(
        val enabled: Boolean = true,
        val channel: String = "ff:events:config-changed",
    )

    data class RollbackProperties(
        val workerEnabled: Boolean = true,
        val pollIntervalMs: Long = 1000,
        val lockTtlMs: Long = 3000,
    )
}
