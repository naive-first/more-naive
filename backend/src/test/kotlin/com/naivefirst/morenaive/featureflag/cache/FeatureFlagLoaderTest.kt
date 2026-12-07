package com.naivefirst.morenaive.featureflag.cache

import com.naivefirst.morenaive.featureflag.internal.FeatureFlag
import com.naivefirst.morenaive.featureflag.internal.FeatureFlagRepository
import java.time.Instant
import java.util.Optional
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.springframework.data.redis.RedisConnectionFailureException

class FeatureFlagLoaderTest {
    @Test
    @DisplayName("Redis 조회가 실패하면 DB 값을 반환한다")
    fun `Redis 조회가 실패하면 DB 값을 반환한다`() {
        // Given
        val featureFlagRedisCache = mock(FeatureFlagRedisCache::class.java)
        given(featureFlagRedisCache.find("demo-v2-rollout")).willThrow(RedisConnectionFailureException("down"))
        given(featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 2L))).willThrow(RedisConnectionFailureException("down"))
        val featureFlagRepository = mock(FeatureFlagRepository::class.java)
        val now = Instant.parse("2026-12-06T00:00:00Z")
        given(featureFlagRepository.findById("demo-v2-rollout")).willReturn(Optional.of(FeatureFlag("demo-v2-rollout", 30, now, now, 2L)))
        val featureFlagLoader = FeatureFlagLoader(featureFlagRedisCache, featureFlagRepository)
        // When
        val state = featureFlagLoader.load("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 2L))
    }
}
