package com.naivefirst.morenaive.featureflag.metrics

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class FeatureFlagMetricsTest {
    @Test
    @DisplayName("성공 3건 실패 1건이면 샘플은 4건이고 에러율은 0.25이다")
    fun `성공 3건 실패 1건이면 샘플은 4건이고 에러율은 0점25이다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 3L, 1L)
        // When
        val sampleCount = metrics.sampleCount
        val errorRate = metrics.errorRate
        // Then
        assertThat(sampleCount).isEqualTo(4L)
        assertThat(errorRate).isEqualTo(0.25)
    }

    @Test
    @DisplayName("성공 0건 실패 5건이면 에러율은 1.0이다")
    fun `성공 0건 실패 5건이면 에러율은 1점0이다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 0L, 5L)
        // When
        val errorRate = metrics.errorRate
        // Then
        assertThat(errorRate).isEqualTo(1.0)
    }

    @Test
    @DisplayName("샘플이 0건이면 에러율은 0.0이다")
    fun `샘플이 0건이면 에러율은 0점0이다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 0L, 0L)
        // When
        val sampleCount = metrics.sampleCount
        val errorRate = metrics.errorRate
        // Then
        assertThat(sampleCount).isEqualTo(0L)
        assertThat(errorRate).isEqualTo(0.0)
    }
}
