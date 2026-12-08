package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import com.naivefirst.morenaive.featureflag.internal.FeatureFlagRepository
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagSync
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock

class FeatureFlagServiceTest {
    private val featureFlagLocalCache: FeatureFlagLocalCache = mock(FeatureFlagLocalCache::class.java)

    @Test
    @DisplayName("비율 0에서 난수 0이면 v1로 판정한다")
    fun `비율 0에서 난수 0이면 v1로 판정한다`() {
        // Given
        given(featureFlagLocalCache.find("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 0, 0L))
        val featureFlagService = serviceWithRandom(0)
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isFalse()
    }

    @Test
    @DisplayName("비율 30에서 난수 29이면 v2로 판정한다")
    fun `비율 30에서 난수 29이면 v2로 판정한다`() {
        // Given
        given(featureFlagLocalCache.find("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 30, 0L))
        val featureFlagService = serviceWithRandom(29)
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isTrue()
    }

    @Test
    @DisplayName("비율 30에서 난수 30이면 v1로 판정한다")
    fun `비율 30에서 난수 30이면 v1로 판정한다`() {
        // Given
        given(featureFlagLocalCache.find("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 30, 0L))
        val featureFlagService = serviceWithRandom(30)
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isFalse()
    }

    @Test
    @DisplayName("비율 100에서 난수 99이면 v2로 판정한다")
    fun `비율 100에서 난수 99이면 v2로 판정한다`() {
        // Given
        given(featureFlagLocalCache.find("demo-v2-rollout")).willReturn(FeatureFlagState("demo-v2-rollout", 100, 0L))
        val featureFlagService = serviceWithRandom(99)
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isTrue()
    }

    @Test
    @DisplayName("플래그가 없으면 난수와 관계없이 v1로 판정한다")
    fun `플래그가 없으면 난수와 관계없이 v1로 판정한다`() {
        // Given
        given(featureFlagLocalCache.find("demo-v2-rollout")).willReturn(null)
        val featureFlagService = serviceWithRandom(0)
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isFalse()
    }

    private fun serviceWithRandom(value: Int): FeatureFlagService {
        return FeatureFlagService(
            featureFlagRepository = mock(FeatureFlagRepository::class.java),
            featureFlagLocalCache = featureFlagLocalCache,
            featureFlagSync = mock(FeatureFlagSync::class.java),
            clock = Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC),
            random = FixedRandom(value),
        )
    }

    private class FixedRandom(private val value: Int) : Random() {
        override fun nextBits(bitCount: Int): Int {
            return value
        }

        override fun nextInt(): Int {
            return value
        }

        override fun nextInt(until: Int): Int {
            return value
        }

        override fun nextInt(from: Int, until: Int): Int {
            return value
        }
    }
}
