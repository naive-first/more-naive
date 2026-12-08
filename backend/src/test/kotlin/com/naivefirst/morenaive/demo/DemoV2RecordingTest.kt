package com.naivefirst.morenaive.demo

import com.naivefirst.morenaive.featureflag.DEMO_KEY
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.FeatureFlagTestConfig
import com.naivefirst.morenaive.featureflag.MutableClock
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagBucketCount
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsRecorder
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsRedis
import com.naivefirst.morenaive.featureflag.resetFeatureFlags
import java.time.Instant
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@SpringBootTest
@AutoConfigureMockMvc
@Import(FeatureFlagTestConfig::class)
class DemoV2RecordingTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val featureFlagService: FeatureFlagService,
    private val faultInjector: FaultInjector,
    private val featureFlagMetricsRecorder: FeatureFlagMetricsRecorder,
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis,
    private val jdbcTemplate: JdbcTemplate,
    private val redisTemplate: StringRedisTemplate,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val clock: MutableClock,
) {
    private val bucketKeys = (1796515199L..1796515202L).map { epochSecond -> "ff:metrics:{demo-v2-rollout}:sec:$epochSecond" }

    @BeforeEach
    fun setUp() {
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        featureFlagMetricsRecorder.flush()
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
        bucketKeys.forEach { key -> redisTemplate.delete(key) }
        redisTemplate.delete("ff:demo:fault")
    }

    @AfterEach
    fun tearDown() {
        runCatching { faultInjector.update(FaultSettings()) }
        runCatching { featureFlagMetricsRecorder.flush() }
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
        bucketKeys.forEach { key -> redisTemplate.delete(key) }
        redisTemplate.delete("ff:demo:fault")
    }

    @Test
    @DisplayName("v2가 지연 100ms 뒤 200으로 성공하면 그 초의 성공 1건으로 기록한다")
    fun `v2가 지연 100ms 뒤 200으로 성공하면 그 초의 성공 1건으로 기록한다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 100)
        faultInjector.update(FaultSettings(0.0, 100L))
        clock.now = Instant.parse("2026-12-06T00:00:01.500Z")
        val startedAt = System.nanoTime()
        // When
        mockMvc.get("/api/demo").andExpect {
            status { isOk() }
            jsonPath("$.version") { value("v2") }
        }
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000
        clock.now = Instant.parse("2026-12-06T00:00:02.100Z")
        featureFlagMetricsRecorder.flush()
        // Then
        assertThat(elapsedMillis).isGreaterThanOrEqualTo(100L)
        val buckets = featureFlagMetricsRedis.read(DEMO_KEY, listOf(1796515201L))
        assertThat(buckets.filter { bucket -> bucket.successCount + bucket.failureCount > 0 })
            .containsExactly(FeatureFlagBucketCount(1796515201L, 1L, 0L))
    }

    @Test
    @DisplayName("v2가 장애 주입으로 503이 되면 그 초의 실패 1건으로 기록한다")
    fun `v2가 장애 주입으로 503이 되면 그 초의 실패 1건으로 기록한다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 100)
        faultInjector.update(FaultSettings(1.0, 0L))
        clock.now = Instant.parse("2026-12-06T00:00:01.500Z")
        // When
        mockMvc.get("/api/demo").andExpect {
            status { isServiceUnavailable() }
            jsonPath("$.version") { value("v2") }
        }
        clock.now = Instant.parse("2026-12-06T00:00:02.100Z")
        featureFlagMetricsRecorder.flush()
        // Then
        val buckets = featureFlagMetricsRedis.read(DEMO_KEY, listOf(1796515201L))
        assertThat(buckets.filter { bucket -> bucket.successCount + bucket.failureCount > 0 })
            .containsExactly(FeatureFlagBucketCount(1796515201L, 0L, 1L))
    }
}
