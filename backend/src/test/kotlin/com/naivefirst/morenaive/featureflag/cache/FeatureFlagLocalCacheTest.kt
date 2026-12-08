package com.naivefirst.morenaive.featureflag.cache

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.benmanes.caffeine.cache.Ticker
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagSync
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Duration
import java.util.concurrent.Executor

class FeatureFlagLocalCacheTest {
    private val featureFlagLoader: FeatureFlagLoader = mock(FeatureFlagLoader::class.java)
    private val fakeTicker = FakeTicker()
    private val pendingRefreshes = mutableListOf<Runnable>()
    private val featureFlagLocalCache = FeatureFlagLocalCache(featureFlagLoader, fakeTicker, Runnable::run)
    private val deferredRefreshCache = FeatureFlagLocalCache(featureFlagLoader, fakeTicker, Executor { pendingRefreshes.add(it) })

    @Test
    @DisplayName("L1에 version 3이 있을 때 version 4를 받으면 4로 교체한다")
    fun `L1에 version 3이 있을 때 version 4를 받으면 4로 교체한다`() {
        // Given
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 4L))
        // Then
        assertThat(updated).isTrue()
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 4L))
    }

    @Test
    @DisplayName("L1에 version 3이 있을 때 version 3을 받으면 무시한다")
    fun `L1에 version 3이 있을 때 version 3을 받으면 무시한다`() {
        // Given
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 3L))
        // Then
        assertThat(updated).isFalse()
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("L1에 version 3이 있을 때 version 2를 받으면 무시한다")
    fun `L1에 version 3이 있을 때 version 2를 받으면 무시한다`() {
        // Given
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 2L))
        // Then
        assertThat(updated).isFalse()
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("L1에 값이 없을 때 version 2를 받으면 2를 저장한다")
    fun `L1에 값이 없을 때 version 2를 받으면 2를 저장한다`() {
        // Given: 빈 L1
        // When
        val updated = featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 2L))
        // Then
        assertThat(updated).isTrue()
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 2L))
    }

    @Test
    @DisplayName("L1에 있는 값은 로더를 부르지 않고 반환하고 evict 후에는 로더 값을 반환한다")
    fun `L1에 있는 값은 로더를 부르지 않고 반환하고 evict 후에는 로더 값을 반환한다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 90, 9L))
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        val cached = featureFlagLocalCache.find("demo-v2-rollout")
        // When
        featureFlagLocalCache.evict("demo-v2-rollout")
        // Then
        assertThat(cached).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 90, 9L))
    }

    @Test
    @DisplayName("로더가 없음을 반환하면 없음도 기억해서 다시 로드하지 않는다")
    fun `로더가 없음을 반환하면 없음도 기억해서 다시 로드하지 않는다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout")).willReturn(null)
        featureFlagLocalCache.find("demo-v2-rollout")
        // When
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isNull()
        verify(featureFlagLoader, times(1)).load("demo-v2-rollout")
    }

    @Test
    @DisplayName("soft TTL 30초 전에는 다시 로드하지 않는다")
    fun `soft TTL 30초 전에는 다시 로드하지 않는다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
        featureFlagLocalCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(29))
        // When
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
        verify(featureFlagLoader, times(1)).load("demo-v2-rollout")
    }

    @Test
    @DisplayName("soft TTL 30초가 지나면 옛 값을 바로 반환하고 뒤에서 새 값으로 교체한다")
    fun `soft TTL 30초가 지나면 옛 값을 바로 반환하고 뒤에서 새 값으로 교체한다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(FeatureFlagState("demo-v2-rollout", 50, 4L))
        deferredRefreshCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(31))
        // When
        val staleState = deferredRefreshCache.find("demo-v2-rollout")
        runPendingRefreshes()
        val refreshedState = deferredRefreshCache.find("demo-v2-rollout")
        // Then
        assertThat(staleState).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
        assertThat(refreshedState).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 4L))
    }

    @Test
    @DisplayName("soft TTL 뒤 갱신이 실패하면 옛 값을 유지하고 다음 요청에서 다시 갱신한다")
    fun `soft TTL 뒤 갱신이 실패하면 옛 값을 유지하고 다음 요청에서 다시 갱신한다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willThrow(RedisConnectionFailureException("down"))
        featureFlagLocalCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(31))
        // When
        featureFlagLocalCache.find("demo-v2-rollout")
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
        verify(featureFlagLoader, times(3)).load("demo-v2-rollout")
    }

    @Test
    @DisplayName("같은 version 재발행이 거절되어도 soft TTL 갱신 시점은 밀리지 않는다")
    fun `같은 version 재발행이 거절되어도 soft TTL 갱신 시점은 밀리지 않는다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(FeatureFlagState("demo-v2-rollout", 50, 4L))
        featureFlagLocalCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(20))
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        fakeTicker.advance(Duration.ofSeconds(11))
        // When
        featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        verify(featureFlagLoader, times(2)).load("demo-v2-rollout")
    }

    @Test
    @DisplayName("hard TTL 60초가 지나면 옛 값을 버리고 새로 로드한 값을 반환한다")
    fun `hard TTL 60초가 지나면 옛 값을 버리고 새로 로드한 값을 반환한다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(FeatureFlagState("demo-v2-rollout", 50, 4L))
        featureFlagLocalCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(61))
        // When
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 4L))
    }

    @Test
    @DisplayName("갱신 도중 구독으로 더 새로운 version이 들어오면 갱신 결과를 버린다")
    fun `갱신 도중 구독으로 더 새로운 version이 들어오면 갱신 결과를 버린다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(FeatureFlagState("demo-v2-rollout", 40, 4L))
        deferredRefreshCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(31))
        deferredRefreshCache.find("demo-v2-rollout")
        // When
        deferredRefreshCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 5L))
        runPendingRefreshes()
        // Then
        assertThat(deferredRefreshCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 5L))
    }

    @Test
    @DisplayName("갱신 도중 삭제로 evict되면 갱신 결과를 L1에 넣지 않는다")
    fun `갱신 도중 삭제로 evict되면 갱신 결과를 L1에 넣지 않는다`() {
        // Given
        given(featureFlagLoader.load("demo-v2-rollout"))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(FeatureFlagState("demo-v2-rollout", 30, 3L))
            .willReturn(null)
        deferredRefreshCache.find("demo-v2-rollout")
        fakeTicker.advance(Duration.ofSeconds(31))
        deferredRefreshCache.find("demo-v2-rollout")
        // When
        deferredRefreshCache.evict("demo-v2-rollout")
        runPendingRefreshes()
        // Then
        assertThat(deferredRefreshCache.find("demo-v2-rollout")).isNull()
    }

    @Test
    @DisplayName("구독한 변경의 version이 L1보다 새로우면 L1에 반영한다")
    fun `구독한 변경의 version이 L1보다 새로우면 L1에 반영한다`() {
        // Given
        val objectMapper = jacksonObjectMapper()
        val sync = syncWith(objectMapper)
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        sync.onMessage(objectMapper.writeValueAsString(FeatureFlagChanged("demo-v2-rollout", 50, 4L, false)))
        // Then
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 4L))
    }

    @Test
    @DisplayName("구독한 변경의 version이 L1보다 오래되면 무시한다")
    fun `구독한 변경의 version이 L1보다 오래되면 무시한다`() {
        // Given
        val objectMapper = jacksonObjectMapper()
        val sync = syncWith(objectMapper)
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        sync.onMessage(objectMapper.writeValueAsString(FeatureFlagChanged("demo-v2-rollout", 50, 2L, false)))
        // Then
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("구독한 변경이 deleted이면 L1에서 제거한다")
    fun `구독한 변경이 deleted이면 L1에서 제거한다`() {
        // Given
        val objectMapper = jacksonObjectMapper()
        val sync = syncWith(objectMapper)
        given(featureFlagLoader.load("demo-v2-rollout")).willReturn(null)
        featureFlagLocalCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        sync.onMessage(objectMapper.writeValueAsString(FeatureFlagChanged("demo-v2-rollout", 30, 3L, true)))
        // Then
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isNull()
    }

    private fun runPendingRefreshes() {
        val refreshes = pendingRefreshes.toList()
        pendingRefreshes.clear()
        refreshes.forEach { it.run() }
    }

    private fun syncWith(objectMapper: ObjectMapper): FeatureFlagSync {
        return FeatureFlagSync(
            featureFlagLocalCache = featureFlagLocalCache,
            featureFlagRedisCache = mock(FeatureFlagRedisCache::class.java),
            redisTemplate = mock(StringRedisTemplate::class.java),
            objectMapper = objectMapper,
        )
    }

    private class FakeTicker : Ticker {
        private var nanos = 0L

        override fun read(): Long {
            return nanos
        }

        fun advance(duration: Duration) {
            nanos += duration.toNanos()
        }
    }
}
