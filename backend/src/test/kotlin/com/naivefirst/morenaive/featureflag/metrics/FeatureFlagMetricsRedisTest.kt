package com.naivefirst.morenaive.featureflag.metrics

import com.naivefirst.morenaive.featureflag.DEMO_KEY
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.redis.connection.DataType
import org.springframework.data.redis.core.StringRedisTemplate

@SpringBootTest
class FeatureFlagMetricsRedisTest @Autowired constructor(
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis,
    private val redisTemplate: StringRedisTemplate,
) {
    private val bucketKeys = listOf(
        "ff:metrics:{demo-v2-rollout}:sec:1000",
        "ff:metrics:{demo-v2-rollout}:sec:1001",
        "ff:metrics:{demo-v2-rollout}:sec:1002",
    )

    @BeforeEach
    @AfterEach
    fun clean() {
        bucketKeys.forEach { key -> redisTemplate.delete(key) }
    }

    @Test
    @DisplayName("버킷 키는 플래그 키를 Cluster 해시태그로 감싼 ff:metrics:{flagKey}:sec:epoch초 형식이다")
    fun `버킷 키는 플래그 키를 Cluster 해시태그로 감싼 ff_metrics_flagKey_sec_epoch초 형식이다`() {
        // Given / When
        val key = FeatureFlagMetricsRedis.bucketKey("demo-v2-rollout", 1796515200L)
        // Then
        assertThat(key).isEqualTo("ff:metrics:{demo-v2-rollout}:sec:1796515200")
    }

    @Test
    @DisplayName("같은 초에 두 번 더하면 성공과 실패가 각각 누적된다")
    fun `같은 초에 두 번 더하면 성공과 실패가 각각 누적된다`() {
        // Given
        featureFlagMetricsRedis.increment(DEMO_KEY, 1000L, 2L, 1L)
        // When
        featureFlagMetricsRedis.increment(DEMO_KEY, 1000L, 3L, 0L)
        // Then
        val buckets = featureFlagMetricsRedis.read(DEMO_KEY, listOf(1000L))
        assertThat(buckets.filter { bucket -> bucket.epochSecond == 1000L }).containsExactly(FeatureFlagBucketCount(1000L, 5L, 1L))
    }

    @Test
    @DisplayName("더한 결과는 ff:metrics:{flagKey}:sec:epoch초 Hash에 저장한다")
    fun `더한 결과는 ff_metrics_flagKey_sec_epoch초 Hash에 저장한다`() {
        // Given / When
        featureFlagMetricsRedis.increment(DEMO_KEY, 1000L, 2L, 1L)
        // Then
        assertThat(redisTemplate.type("ff:metrics:{demo-v2-rollout}:sec:1000")).isEqualTo(DataType.HASH)
    }

    @Test
    @DisplayName("초 버킷에는 30초 이하의 만료 시간이 걸린다")
    fun `초 버킷에는 30초 이하의 만료 시간이 걸린다`() {
        // Given
        featureFlagMetricsRedis.increment(DEMO_KEY, 1000L, 2L, 1L)
        // When
        val ttl = redisTemplate.getExpire("ff:metrics:{demo-v2-rollout}:sec:1000")
        // Then
        assertThat(ttl).isBetween(1L, 30L)
    }

    @Test
    @DisplayName("여러 초를 읽으면 각 초의 성공과 실패를 돌려주고 없는 초는 0건으로 취급한다")
    fun `여러 초를 읽으면 각 초의 성공과 실패를 돌려주고 없는 초는 0건으로 취급한다`() {
        // Given
        featureFlagMetricsRedis.increment(DEMO_KEY, 1000L, 2L, 1L)
        featureFlagMetricsRedis.increment(DEMO_KEY, 1002L, 3L, 4L)
        // When
        val buckets = featureFlagMetricsRedis.read(DEMO_KEY, listOf(1000L, 1001L, 1002L))
        // Then
        assertThat(buckets.filter { bucket -> bucket.successCount + bucket.failureCount > 0 })
            .containsExactlyInAnyOrder(FeatureFlagBucketCount(1000L, 2L, 1L), FeatureFlagBucketCount(1002L, 3L, 4L))
        assertThat(buckets.sumOf { bucket -> bucket.successCount }).isEqualTo(5L)
        assertThat(buckets.sumOf { bucket -> bucket.failureCount }).isEqualTo(5L)
    }
}
