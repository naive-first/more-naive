package com.naivefirst.morenaive.featureflag.cache

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript

@SpringBootTest
class FeatureFlagRedisCacheTest @Autowired constructor(
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val redisTemplate: StringRedisTemplate,
) {
    @BeforeEach
    @AfterEach
    fun clean() {
        redisTemplate.delete("ff:flags")
    }

    @Test
    @DisplayName("저장된 version 3보다 큰 version 4를 받으면 4로 교체한다")
    fun `저장된 version 3보다 큰 version 4를 받으면 4로 교체한다`() {
        // Given
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 4L))
        // Then
        assertThat(updated).isTrue()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 4L))
    }

    @Test
    @DisplayName("저장된 version 3과 같은 version 3을 받으면 무시한다")
    fun `저장된 version 3과 같은 version 3을 받으면 무시한다`() {
        // Given
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 3L))
        // Then
        assertThat(updated).isFalse()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("저장된 version 3보다 작은 version 2를 받으면 무시한다")
    fun `저장된 version 3보다 작은 version 2를 받으면 무시한다`() {
        // Given
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val updated = featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 2L))
        // Then
        assertThat(updated).isFalse()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("저장된 값이 없을 때 version 2를 받으면 2를 저장한다")
    fun `저장된 값이 없을 때 version 2를 받으면 2를 저장한다`() {
        // Given / When
        val updated = featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 50, 2L))
        // Then
        assertThat(updated).isTrue()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 2L))
        assertThat(redisTemplate.opsForHash<String, String>().hasKey("ff:flags", "demo-v2-rollout")).isTrue()
    }

    @Test
    @DisplayName("값이 없으면 putIfAbsent는 저장하고 true를 반환한다")
    fun `값이 없으면 putIfAbsent는 저장하고 true를 반환한다`() {
        // Given / When
        val stored = featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 0L))
        // Then
        assertThat(stored).isTrue()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 0L))
        assertThat(redisTemplate.opsForHash<String, String>().hasKey("ff:flags", "demo-v2-rollout")).isTrue()
    }

    @Test
    @DisplayName("값이 이미 있으면 putIfAbsent는 더 큰 version이어도 덮지 않고 false를 반환한다")
    fun `값이 이미 있으면 putIfAbsent는 더 큰 version이어도 덮지 않고 false를 반환한다`() {
        // Given
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        val stored = featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 50, 4L))
        // Then
        assertThat(stored).isFalse()
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 3L))
    }

    @Test
    @DisplayName("값이 없으면 get은 null을 반환한다")
    fun `값이 없으면 get은 null을 반환한다`() {
        // Given / When / Then
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isNull()
    }

    @Test
    @DisplayName("delete는 ff:flags 해시에서 해당 플래그 필드를 지운다")
    fun `delete는 ff_flags 해시에서 해당 플래그 필드를 지운다`() {
        // Given
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("demo-v2-rollout", 30, 3L))
        // When
        featureFlagRedisCache.delete("demo-v2-rollout")
        // Then
        assertThat(featureFlagRedisCache.find("demo-v2-rollout")).isNull()
        assertThat(redisTemplate.opsForHash<String, String>().hasKey("ff:flags", "demo-v2-rollout")).isFalse()
    }
    @Test
    @DisplayName("저장한 값에는 60초 이하의 만료 시간이 걸린다")
    fun `저장한 값에는 60초 이하의 만료 시간이 걸린다`() {
        // Given
        featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 30, 3L))
        featureFlagRedisCache.putIfAbsent(FeatureFlagState("other-flag", 10, 0L))
        // When
        val ttls = listOf("demo-v2-rollout", "other-flag").map { field -> fieldTtlSeconds(field) }
        // Then
        assertThat(ttls).allSatisfy { ttl -> assertThat(ttl).isBetween(1L, 60L) }
    }

    private fun fieldTtlSeconds(field: String): Long {
        val script = RedisScript.of("return redis.call('HTTL', KEYS[1], 'FIELDS', 1, ARGV[1])", List::class.java)
        val result = redisTemplate.execute(script, listOf("ff:flags"), field)
        return result.first() as Long
    }
}
