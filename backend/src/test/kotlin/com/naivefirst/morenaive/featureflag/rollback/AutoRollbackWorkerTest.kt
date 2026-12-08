package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.internal.FeatureFlag
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetrics
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsReader
import java.time.Instant
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.data.redis.RedisConnectionFailureException

class AutoRollbackWorkerTest {
    private val featureFlagService: FeatureFlagService = mock(FeatureFlagService::class.java)
    private val featureFlagMetricsReader: FeatureFlagMetricsReader = mock(FeatureFlagMetricsReader::class.java)
    private val worker = AutoRollbackWorker(featureFlagService, featureFlagMetricsReader, AutoRollbackPolicy(AutoRollbackProperties(20L, 0.2)))

    @Test
    @DisplayName("비율 0인 플래그는 지표를 읽지 않고 건너뛴다")
    fun `비율 0인 플래그는 지표를 읽지 않고 건너뛴다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("demo-v2-rollout", 0, UPDATED_AT)))
        // When
        worker.check()
        // Then
        verifyNoInteractions(featureFlagMetricsReader)
        verify(featureFlagService, never()).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("enum에 없는 키 foo의 플래그는 지표를 읽지 않고 건너뛴다")
    fun `enum에 없는 키 foo의 플래그는 지표를 읽지 않고 건너뛴다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("foo", 30, UPDATED_AT)))
        // When
        worker.check()
        // Then
        verifyNoInteractions(featureFlagMetricsReader)
        verify(featureFlagService, never()).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("비율 30인 플래그는 updatedAt 기준 지표를 읽고 샘플 20건 중 실패 4건이면 롤백한다")
    fun `비율 30인 플래그는 updatedAt 기준 지표를 읽고 샘플 20건 중 실패 4건이면 롤백한다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("demo-v2-rollout", 30, UPDATED_AT)))
        given(featureFlagMetricsReader.read("demo-v2-rollout", UPDATED_AT))
            .willReturn(FeatureFlagMetrics("demo-v2-rollout", 10, 16L, 4L))
        // When
        worker.check()
        // Then
        verify(featureFlagMetricsReader).read("demo-v2-rollout", UPDATED_AT)
        verify(featureFlagService, times(1)).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("비율 30인 플래그라도 샘플 20건 중 실패 3건이면 롤백하지 않는다")
    fun `비율 30인 플래그라도 샘플 20건 중 실패 3건이면 롤백하지 않는다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("demo-v2-rollout", 30, UPDATED_AT)))
        given(featureFlagMetricsReader.read("demo-v2-rollout", UPDATED_AT))
            .willReturn(FeatureFlagMetrics("demo-v2-rollout", 10, 17L, 3L))
        // When
        worker.check()
        // Then
        verify(featureFlagService, never()).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("비율 30인 플래그라도 샘플 19건이 모두 실패면 롤백하지 않는다")
    fun `비율 30인 플래그라도 샘플 19건이 모두 실패면 롤백하지 않는다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("demo-v2-rollout", 30, UPDATED_AT)))
        given(featureFlagMetricsReader.read("demo-v2-rollout", UPDATED_AT))
            .willReturn(FeatureFlagMetrics("demo-v2-rollout", 10, 0L, 19L))
        // When
        worker.check()
        // Then
        verify(featureFlagService, never()).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("지표를 읽다 Redis가 실패하면 그번 판정은 건너뛰고 예외를 던지지 않는다")
    fun `지표를 읽다 Redis가 실패하면 그번 판정은 건너뛰고 예외를 던지지 않는다`() {
        // Given
        given(featureFlagService.list()).willReturn(listOf(flag("demo-v2-rollout", 30, UPDATED_AT)))
        given(featureFlagMetricsReader.read("demo-v2-rollout", UPDATED_AT))
            .willThrow(RedisConnectionFailureException("redis down"))
        // When / Then
        assertThatCode { worker.check() }.doesNotThrowAnyException()
        verify(featureFlagService, never()).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("앞 플래그의 지표 읽기가 실패해도 뒤 플래그는 판정해 롤백한다")
    fun `앞 플래그의 지표 읽기가 실패해도 뒤 플래그는 판정해 롤백한다`() {
        // Given
        given(featureFlagService.list()).willReturn(
            listOf(flag("demo-v2-rollout", 30, FAILING_UPDATED_AT), flag("demo-v2-rollout", 30, UPDATED_AT)),
        )
        given(featureFlagMetricsReader.read("demo-v2-rollout", FAILING_UPDATED_AT))
            .willThrow(RedisConnectionFailureException("redis down"))
        given(featureFlagMetricsReader.read("demo-v2-rollout", UPDATED_AT))
            .willReturn(FeatureFlagMetrics("demo-v2-rollout", 10, 800L, 200L))
        // When / Then
        assertThatCode { worker.check() }.doesNotThrowAnyException()
        verify(featureFlagMetricsReader).read("demo-v2-rollout", UPDATED_AT)
        verify(featureFlagService, times(1)).rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    private fun flag(flagKey: String, rolloutPercentage: Int, updatedAt: Instant): FeatureFlag {
        return FeatureFlag(flagKey, rolloutPercentage, Instant.parse("2026-12-06T00:00:00Z"), updatedAt, 0L)
    }

    companion object {
        private val UPDATED_AT = Instant.parse("2026-12-06T00:00:05Z")
        private val FAILING_UPDATED_AT = Instant.parse("2026-12-06T00:00:01Z")
    }
}
