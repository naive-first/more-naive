package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import com.naivefirst.morenaive.featureflag.rollback.AutoRollbackEvaluator
import com.naivefirst.morenaive.featureflag.rollback.WindowMetrics
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant

class AutoRollbackEvaluatorTest {
    private val evaluator = AutoRollbackEvaluator()

    private fun flag(
        rollout: Int = 50,
        autoRollbackEnabled: Boolean = true,
        threshold: Double = 0.20,
        minSampleSize: Int = 20,
    ): FeatureFlagSnapshot = FeatureFlagSnapshot(
        flagKey = "demo-v2-rollout",
        rolloutPercentage = rollout,
        status = FlagStatus.ACTIVE,
        autoRollbackEnabled = autoRollbackEnabled,
        errorRateThreshold = threshold,
        minSampleSize = minSampleSize,
        windowSeconds = 10,
        metricsResetAt = Instant.EPOCH,
        version = 1L,
    )

    @Test
    @DisplayName("샘플 수와 에러율 임계치를 모두 충족하면 자동 롤백을 결정한다")
    fun `triggers rollback when sample size and error rate meet threshold`() {
        val metrics = WindowMetrics.of("demo-v2-rollout", 10, successCount = 16, failureCount = 4)
        val decision = evaluator.evaluate(flag(), metrics)

        assertThat(decision.shouldRollback).isTrue()
        assertThat(decision.reason).contains("20.00%")
    }

    @Test
    @DisplayName("샘플 수가 minSampleSize 미만이면 에러율이 100%여도 롤백하지 않는다")
    fun `does not trigger rollback when sample size is insufficient`() {
        val metrics = WindowMetrics.of("demo-v2-rollout", 10, successCount = 0, failureCount = 19)
        assertThat(evaluator.evaluate(flag(), metrics).shouldRollback).isFalse()
    }

    @Test
    @DisplayName("autoRollbackEnabled가 false이거나 rollout이 0%이면 롤백하지 않는다")
    fun `does not trigger rollback when disabled or already zero`() {
        val highError = WindowMetrics.of("demo-v2-rollout", 10, successCount = 0, failureCount = 30)

        assertThat(evaluator.evaluate(flag(autoRollbackEnabled = false), highError).shouldRollback).isFalse()
        assertThat(evaluator.evaluate(flag(rollout = 0), highError).shouldRollback).isFalse()
    }

    @Test
    @DisplayName("에러율이 임계치 미만이면 롤백하지 않는다")
    fun `does not trigger rollback when error rate is below threshold`() {
        val metrics = WindowMetrics.of("demo-v2-rollout", 10, successCount = 81, failureCount = 19)
        assertThat(evaluator.evaluate(flag(), metrics).shouldRollback).isFalse()
    }
}
