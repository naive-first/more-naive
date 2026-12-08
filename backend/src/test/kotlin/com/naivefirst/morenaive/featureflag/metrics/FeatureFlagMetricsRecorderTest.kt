package com.naivefirst.morenaive.featureflag.metrics

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.MutableClock
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.reset
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.data.redis.RedisConnectionFailureException

class FeatureFlagMetricsRecorderTest {
    private val featureFlagMetricsRedis: FeatureFlagMetricsRedis = mock(FeatureFlagMetricsRedis::class.java)
    private val clock = MutableClock(Instant.ofEpochMilli(1_000_200))
    private val recorder = FeatureFlagMetricsRecorder(featureFlagMetricsRedis, clock)

    @Test
    @DisplayName("성공과 실패를 기록만 하고 flush하기 전에는 Redis를 호출하지 않는다")
    fun `성공과 실패를 기록만 하고 flush하기 전에는 Redis를 호출하지 않는다`() {
        // Given
        clock.now = Instant.ofEpochMilli(1_000_200)
        // When
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        verifyNoInteractions(featureFlagMetricsRedis)
    }

    @Test
    @DisplayName("요청이 일어난 초별로 성공과 실패를 세어 flush 때 초마다 Redis에 더한다")
    fun `요청이 일어난 초별로 성공과 실패를 세어 flush 때 초마다 Redis에 더한다`() {
        // Given
        clock.now = Instant.ofEpochMilli(1_000_200)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_000_999)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_001_700)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_002_100)
        // When
        recorder.flush()
        // Then
        verify(featureFlagMetricsRedis).increment("demo-v2-rollout", 1000L, 2L, 2L)
        verify(featureFlagMetricsRedis).increment("demo-v2-rollout", 1001L, 1L, 0L)
    }

    @Test
    @DisplayName("한 번 flush한 집계는 다음 flush 때 다시 보내지 않는다")
    fun `한 번 flush한 집계는 다음 flush 때 다시 보내지 않는다`() {
        // Given
        clock.now = Instant.ofEpochMilli(1_000_200)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_001_100)
        recorder.flush()
        // When
        recorder.flush()
        // Then
        verify(featureFlagMetricsRedis, times(1)).increment("demo-v2-rollout", 1000L, 1L, 1L)
    }

    @Test
    @DisplayName("Redis 쓰기가 실패해도 flush는 예외를 던지지 않고 그 묶음은 버린다")
    fun `Redis 쓰기가 실패해도 flush는 예외를 던지지 않고 그 묶음은 버린다`() {
        // Given
        clock.now = Instant.ofEpochMilli(1_000_200)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_001_100)
        doThrow(RedisConnectionFailureException("redis down"))
            .`when`(featureFlagMetricsRedis).increment(anyString(), anyLong(), anyLong(), anyLong())
        // When
        assertThatCode { recorder.flush() }.doesNotThrowAnyException()
        reset(featureFlagMetricsRedis)
        recorder.flush()
        // Then
        verify(featureFlagMetricsRedis, never()).increment("demo-v2-rollout", 1000L, 1L, 1L)
    }

    @Test
    @DisplayName("Redis 쓰기 실패 뒤에 기록한 결과는 다음 flush 때 정상으로 보낸다")
    fun `Redis 쓰기 실패 뒤에 기록한 결과는 다음 flush 때 정상으로 보낸다`() {
        // Given
        clock.now = Instant.ofEpochMilli(1_000_200)
        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_001_100)
        doThrow(RedisConnectionFailureException("redis down"))
            .`when`(featureFlagMetricsRedis).increment(anyString(), anyLong(), anyLong(), anyLong())
        recorder.flush()
        reset(featureFlagMetricsRedis)
        clock.now = Instant.ofEpochMilli(1_001_300)
        recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
        clock.now = Instant.ofEpochMilli(1_002_100)
        // When
        recorder.flush()
        // Then
        verify(featureFlagMetricsRedis).increment("demo-v2-rollout", 1001L, 1L, 0L)
        verify(featureFlagMetricsRedis, never()).increment("demo-v2-rollout", 1000L, 0L, 1L)
    }

    @Test
    @DisplayName("여러 스레드가 기록하는 도중에 flush해도 성공 8000건과 실패 4000건이 빠짐없이 Redis에 더해진다")
    fun `여러 스레드가 기록하는 도중에 flush해도 성공 8000건과 실패 4000건이 빠짐없이 Redis에 더해진다`() {
        // Given
        val sentSuccessCount = AtomicLong()
        val sentFailureCount = AtomicLong()
        doAnswer { invocation ->
            sentSuccessCount.addAndGet(invocation.getArgument(2))
            sentFailureCount.addAndGet(invocation.getArgument(3))
            null
        }.`when`(featureFlagMetricsRedis).increment(anyString(), anyLong(), anyLong(), anyLong())
        val executor = Executors.newFixedThreadPool(4)
        val startSignal = CountDownLatch(1)
        repeat(4) {
            executor.submit {
                startSignal.await()
                repeat(2_000) {
                    recorder.recordSuccess(FeatureFlagKey.DEMO_V2_ROLLOUT)
                    if (it % 2 == 0) {
                        recorder.recordFailure(FeatureFlagKey.DEMO_V2_ROLLOUT)
                    }
                }
            }
        }
        // When
        startSignal.countDown()
        while (!executor.isTerminated) {
            recorder.flush()
            executor.shutdown()
            executor.awaitTermination(1, TimeUnit.MILLISECONDS)
        }
        recorder.flush()
        // Then
        assertThat(sentSuccessCount.get()).isEqualTo(8_000L)
        assertThat(sentFailureCount.get()).isEqualTo(4_000L)
    }
}
