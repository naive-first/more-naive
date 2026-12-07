package com.naivefirst.morenaive.featureflag.sync

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLoader
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.BDDMockito.given
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.core.StringRedisTemplate

class FeatureFlagSyncTest {
    @Test
    @DisplayName("Redis 쓰기가 실패해도 내 L1에는 새 값을 반영하고 발행을 시도한다")
    fun `Redis 쓰기가 실패해도 내 L1에는 새 값을 반영하고 발행을 시도한다`() {
        // Given
        val featureFlagLocalCache = FeatureFlagLocalCache(mock(FeatureFlagLoader::class.java))
        val featureFlagRedisCache = mock(FeatureFlagRedisCache::class.java)
        given(featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 0, 4L)))
            .willThrow(RedisConnectionFailureException("down"))
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val featureFlagSync = FeatureFlagSync(featureFlagLocalCache, featureFlagRedisCache, redisTemplate, jacksonObjectMapper())
        // When
        featureFlagSync.onChanged(FeatureFlagChanged("demo-v2-rollout", 0, 4L))
        // Then
        assertThat(featureFlagLocalCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 0, 4L))
        verify(redisTemplate).convertAndSend(eq("ff:changes"), anyString())
    }
}
