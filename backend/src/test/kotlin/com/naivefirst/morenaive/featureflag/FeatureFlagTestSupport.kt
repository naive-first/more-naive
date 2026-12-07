package com.naivefirst.morenaive.featureflag

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagSync
import java.sql.Connection
import java.sql.SQLException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.data.redis.connection.MessageListener
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.listener.ChannelTopic
import org.springframework.data.redis.listener.RedisMessageListenerContainer
import org.springframework.jdbc.core.JdbcTemplate

const val DEMO_KEY = "demo-v2-rollout"

class MutableClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId {
        return ZoneOffset.UTC
    }

    override fun withZone(zone: ZoneId): Clock {
        return this
    }

    override fun instant(): Instant {
        return now
    }
}

@TestConfiguration
class FeatureFlagTestConfig {
    @Bean
    @Primary
    fun testClock(): MutableClock {
        return MutableClock(Instant.parse("2026-12-06T00:00:00Z"))
    }
}

fun resetFeatureFlags(jdbcTemplate: JdbcTemplate, redisTemplate: StringRedisTemplate, featureFlagLocalCache: FeatureFlagLocalCache) {
    jdbcTemplate.update("DELETE FROM feature_flags")
    redisTemplate.delete(FeatureFlagRedisCache.HASH_KEY)
    featureFlagLocalCache.evict(DEMO_KEY)
}

fun insertFlagRow(connection: Connection, flagKey: String, rolloutPercentage: Int, version: Long) {
    connection.prepareStatement(
        "INSERT INTO feature_flags (flag_key, rollout_percentage, version, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
    ).use {
        it.setString(1, flagKey)
        it.setInt(2, rolloutPercentage)
        it.setLong(3, version)
        it.executeUpdate()
    }
}

fun insertFlagRow(jdbcTemplate: JdbcTemplate, flagKey: String, rolloutPercentage: Int, version: Long) {
    jdbcTemplate.update(
        "INSERT INTO feature_flags (flag_key, rollout_percentage, version, created_at, updated_at) VALUES (?, ?, ?, now(), now())",
        flagKey,
        rolloutPercentage,
        version,
    )
}

fun awaitLockWait(jdbcTemplate: JdbcTemplate, task: Future<*>) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (System.nanoTime() < deadline && !task.isDone) {
        val waiting = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'",
            Long::class.java,
        )
        if (waiting!! > 0) return
        Thread.sleep(20)
    }
}

fun causesOf(error: Throwable): List<Throwable> {
    return generateSequence(error) { throwable -> throwable.cause }.take(20).toList()
}

fun isCheckViolation(error: Throwable): Boolean {
    return hasSqlState(error, CHECK_VIOLATION)
}

fun isDuplicateKey(error: Throwable): Boolean {
    return hasSqlState(error, UNIQUE_VIOLATION)
}

fun isOptimisticLockConflict(error: Throwable): Boolean {
    return causesOf(error).any { cause ->
        cause is OptimisticLockingFailureException ||
            cause is jakarta.persistence.OptimisticLockException ||
            cause is org.hibernate.StaleStateException
    }
}

private fun hasSqlState(error: Throwable, sqlState: String): Boolean {
    return causesOf(error).any { cause -> cause is SQLException && cause.sqlState == sqlState }
}

private const val CHECK_VIOLATION = "23514"
private const val UNIQUE_VIOLATION = "23505"

class FeatureFlagChangeSubscriber(connectionFactory: RedisConnectionFactory, private val objectMapper: ObjectMapper) : AutoCloseable {
    private val messages = LinkedBlockingQueue<String>()
    private val container = RedisMessageListenerContainer()

    init {
        container.setConnectionFactory(connectionFactory)
        val listener = MessageListener { message, _ -> messages.add(String(message.body)) }
        container.addMessageListener(listener, ChannelTopic(FeatureFlagSync.CHANNEL))
        container.afterPropertiesSet()
        container.start()
    }

    fun next(timeoutMillis: Long = 5_000): FeatureFlagChanged? {
        val payload = messages.poll(timeoutMillis, TimeUnit.MILLISECONDS) ?: return null
        return objectMapper.readValue(payload, FeatureFlagChanged::class.java)
    }

    override fun close() {
        container.destroy()
    }
}
