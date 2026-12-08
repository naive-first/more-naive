package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.DEMO_KEY
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.FeatureFlagTestConfig
import com.naivefirst.morenaive.featureflag.MutableClock
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsRedis
import com.naivefirst.morenaive.featureflag.resetFeatureFlags
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.jdbc.core.JdbcTemplate

@SpringBootTest
@Import(FeatureFlagTestConfig::class)
class AutoRollbackWorkerIntegrationTest @Autowired constructor(
    private val autoRollbackWorker: AutoRollbackWorker,
    private val featureFlagService: FeatureFlagService,
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis,
    private val jdbcTemplate: JdbcTemplate,
    private val redisTemplate: StringRedisTemplate,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val clock: MutableClock,
) {
    private val bucketKeys = (1796515198L..1796515212L).map { epochSecond -> "ff:metrics:{demo-v2-rollout}:sec:$epochSecond" }

    @BeforeEach
    fun setUp() {
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
        bucketKeys.forEach { key -> redisTemplate.delete(key) }
    }

    @AfterEach
    fun tearDown() {
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
        bucketKeys.forEach { key -> redisTemplate.delete(key) }
    }

    @Test
    @DisplayName("직전 10초 샘플 36건 중 실패 9건이면 워커가 비율 30인 플래그를 0으로 롤백한다")
    fun `직전 10초 샘플 36건 중 실패 9건이면 워커가 비율 30인 플래그를 0으로 롤백한다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        (1796515201L..1796515209L).forEach { epochSecond -> featureFlagMetricsRedis.increment(DEMO_KEY, epochSecond, 3L, 1L) }
        clock.now = Instant.parse("2026-12-06T00:00:10.400Z")
        // When
        autoRollbackWorker.check()
        // Then
        assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 0, "version" to 1L))
    }

    @Test
    @DisplayName("직전 10초 샘플 90건 중 실패 9건이면 워커는 비율 30을 그대로 둔다")
    fun `직전 10초 샘플 90건 중 실패 9건이면 워커는 비율 30을 그대로 둔다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        (1796515201L..1796515209L).forEach { epochSecond -> featureFlagMetricsRedis.increment(DEMO_KEY, epochSecond, 9L, 1L) }
        clock.now = Instant.parse("2026-12-06T00:00:10.400Z")
        // When
        autoRollbackWorker.check()
        // Then
        assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 30, "version" to 0L))
    }

    @Test
    @DisplayName("두 서버의 워커가 동시에 롤백을 판정해도 DB는 한 번만 바뀐다")
    fun `두 서버의 워커가 동시에 롤백을 판정해도 DB는 한 번만 바뀐다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        (1796515201L..1796515209L).forEach { epochSecond -> featureFlagMetricsRedis.increment(DEMO_KEY, epochSecond, 3L, 1L) }
        clock.now = Instant.parse("2026-12-06T00:00:10.400Z")
        val start = CountDownLatch(1)
        // When
        val checks = (1..2).map {
            CompletableFuture.runAsync {
                start.await()
                autoRollbackWorker.check()
            }
        }
        start.countDown()
        checks.forEach { check -> check.get(10, TimeUnit.SECONDS) }
        // Then
        assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 0, "version" to 1L))
    }

    private fun flagRow(): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT rollout_percentage, version FROM feature_flags WHERE flag_key = 'demo-v2-rollout'")
}
