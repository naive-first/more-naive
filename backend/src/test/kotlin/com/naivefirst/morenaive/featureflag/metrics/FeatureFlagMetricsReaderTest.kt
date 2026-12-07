package com.naivefirst.morenaive.featureflag.metrics

import com.naivefirst.morenaive.featureflag.DEMO_KEY
import com.naivefirst.morenaive.featureflag.MutableClock
import java.time.Instant
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyString
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock

class FeatureFlagMetricsReaderTest {
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis = mock(FeatureFlagMetricsRedis::class.java)
    private val clock = MutableClock(Instant.ofEpochMilli(100_400))
    private val reader = FeatureFlagMetricsReader(featureFlagMetricsRedis, FeatureFlagMetricsProperties(10), clock)

    @BeforeEach
    fun setUp() {
        given(featureFlagMetricsRedis.read(anyString(), anyList())).willAnswer { invocation ->
            invocation.getArgument<List<Long>>(1)
                .filter { epochSecond -> epochSecond in 80L..100L }
                .map { epochSecond -> FeatureFlagBucketCount(epochSecond, epochSecond, 1L) }
        }
    }

    @Test
    @DisplayName("지금 100.4초이고 updatedAt이 50초이면 90초부터 99초까지 센다")
    fun `지금 100점4초이고 updatedAt이 50초이면 90초부터 99초까지 센다`() {
        // Given
        clock.now = Instant.ofEpochMilli(100_400)
        // When
        val metrics = reader.read(DEMO_KEY, Instant.ofEpochSecond(50))
        // Then
        assertThat(metrics).isEqualTo(FeatureFlagMetrics("demo-v2-rollout", 10, 945L, 10L))
    }

    @Test
    @DisplayName("지금 100.4초이고 updatedAt이 95.3초이면 96초부터 99초까지 센다")
    fun `지금 100점4초이고 updatedAt이 95점3초이면 96초부터 99초까지 센다`() {
        // Given
        clock.now = Instant.ofEpochMilli(100_400)
        // When
        val metrics = reader.read(DEMO_KEY, Instant.ofEpochMilli(95_300))
        // Then
        assertThat(metrics).isEqualTo(FeatureFlagMetrics("demo-v2-rollout", 10, 390L, 4L))
    }

    @Test
    @DisplayName("지금 100.4초이고 updatedAt이 99.8초이면 세는 초가 없어 0건이다")
    fun `지금 100점4초이고 updatedAt이 99점8초이면 세는 초가 없어 0건이다`() {
        // Given
        clock.now = Instant.ofEpochMilli(100_400)
        // When
        val metrics = reader.read(DEMO_KEY, Instant.ofEpochMilli(99_800))
        // Then
        assertThat(metrics).isEqualTo(FeatureFlagMetrics("demo-v2-rollout", 10, 0L, 0L))
    }
}
