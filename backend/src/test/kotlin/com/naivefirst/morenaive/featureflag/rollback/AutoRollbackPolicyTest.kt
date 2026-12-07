package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetrics
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class AutoRollbackPolicyTest {
    private val autoRollbackPolicy = AutoRollbackPolicy(AutoRollbackProperties(20L, 0.2))

    @Test
    @DisplayName("샘플 19건 중 실패 19건이면 샘플이 모자라 롤백하지 않는다")
    fun `샘플 19건 중 실패 19건이면 샘플이 모자라 롤백하지 않는다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 0L, 19L)
        // When
        val shouldRollBack = autoRollbackPolicy.shouldRollBack(metrics)
        // Then
        assertThat(shouldRollBack).isFalse()
    }

    @Test
    @DisplayName("샘플 20건 중 실패 4건(20%)이면 경계값이라 롤백한다")
    fun `샘플 20건 중 실패 4건(20%)이면 경계값이라 롤백한다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 16L, 4L)
        // When
        val shouldRollBack = autoRollbackPolicy.shouldRollBack(metrics)
        // Then
        assertThat(shouldRollBack).isTrue()
    }

    @Test
    @DisplayName("샘플 20건 중 실패 3건(15%)이면 롤백하지 않는다")
    fun `샘플 20건 중 실패 3건(15%)이면 롤백하지 않는다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 17L, 3L)
        // When
        val shouldRollBack = autoRollbackPolicy.shouldRollBack(metrics)
        // Then
        assertThat(shouldRollBack).isFalse()
    }

    @Test
    @DisplayName("샘플 1000건 중 실패 200건이면 롤백한다")
    fun `샘플 1000건 중 실패 200건이면 롤백한다`() {
        // Given
        val metrics = FeatureFlagMetrics("demo-v2-rollout", 10, 800L, 200L)
        // When
        val shouldRollBack = autoRollbackPolicy.shouldRollBack(metrics)
        // Then
        assertThat(shouldRollBack).isTrue()
    }
}
