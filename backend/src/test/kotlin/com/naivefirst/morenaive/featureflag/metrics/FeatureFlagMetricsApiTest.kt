package com.naivefirst.morenaive.featureflag.metrics

import com.naivefirst.morenaive.featureflag.DEMO_KEY
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.FeatureFlagTestConfig
import com.naivefirst.morenaive.featureflag.MutableClock
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.resetFeatureFlags
import java.time.Instant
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
class FeatureFlagMetricsApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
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
    @DisplayName("지표 조회는 200과 함께 updatedAt 이후 직전 10초의 성공·실패·에러율을 반환한다")
    fun `지표 조회는 200과 함께 updatedAt 이후 직전 10초의 성공·실패·에러율을 반환한다`() {
        // Given
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        featureFlagMetricsRedis.increment(DEMO_KEY, 1796515199L, 100L, 100L)
        featureFlagMetricsRedis.increment(DEMO_KEY, 1796515200L, 100L, 100L)
        (1796515201L..1796515209L).forEach { epochSecond -> featureFlagMetricsRedis.increment(DEMO_KEY, epochSecond, 3L, 1L) }
        featureFlagMetricsRedis.increment(DEMO_KEY, 1796515210L, 1000L, 1000L)
        clock.now = Instant.parse("2026-12-06T00:00:10.400Z")
        // When / Then
        mockMvc.get("/api/feature-flags/demo-v2-rollout/metrics").andExpect {
            status { isOk() }
            content {
                json(
                    """{"flagKey":"demo-v2-rollout","windowSeconds":10,"successCount":27,"failureCount":9,"errorRate":0.25}""",
                    true,
                )
            }
        }
    }

    @Test
    @DisplayName("집계 구간에 결과가 없으면 지표 조회는 0건과 에러율 0.0을 반환한다")
    fun `집계 구간에 결과가 없으면 지표 조회는 0건과 에러율 0점0을 반환한다`() {
        // Given
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        clock.now = Instant.parse("2026-12-06T00:00:10.400Z")
        // When / Then
        mockMvc.get("/api/feature-flags/demo-v2-rollout/metrics").andExpect {
            status { isOk() }
            content {
                json(
                    """{"flagKey":"demo-v2-rollout","windowSeconds":10,"successCount":0,"failureCount":0,"errorRate":0.0}""",
                    true,
                )
            }
        }
    }

    @Test
    @DisplayName("저장되지 않은 플래그의 지표 조회는 404와 message를 반환한다")
    fun `저장되지 않은 플래그의 지표 조회는 404와 message를 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/feature-flags/demo-v2-rollout/metrics").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
    }

    @Test
    @DisplayName("enum에 없는 키 foo의 지표 조회는 404와 message를 반환한다")
    fun `enum에 없는 키 foo의 지표 조회는 404와 message를 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/feature-flags/foo/metrics").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
    }
}
