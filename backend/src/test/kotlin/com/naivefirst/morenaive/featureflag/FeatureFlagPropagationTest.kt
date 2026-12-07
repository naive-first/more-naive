package com.naivefirst.morenaive.featureflag

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.put

@SpringBootTest
@AutoConfigureMockMvc
@Import(FeatureFlagTestConfig::class)
class FeatureFlagPropagationTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    private val jdbcTemplate: JdbcTemplate,
    private val redisTemplate: StringRedisTemplate,
    private val connectionFactory: RedisConnectionFactory,
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val featureFlagService: FeatureFlagService,
) {
    @BeforeEach
    fun setUp() {
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
    }

    @AfterEach
    fun tearDown() {
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
    }

    @Test
    @DisplayName("플래그가 DB에 없으면 isEnabled는 false를 반환한다")
    fun `플래그가 DB에 없으면 isEnabled는 false를 반환한다`() {
        // Given: feature_flags와 ff:flags가 비어 있다.
        // When
        val enabled = featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(enabled).isFalse()
    }

    @Test
    @DisplayName("DB에만 있고 Redis에 없는 플래그를 조회하면 DB 값을 반환하고 Redis에 채운다")
    fun `DB에만 있고 Redis에 없는 플래그를 조회하면 DB 값을 반환하고 Redis에 채운다`() {
        // Given
        insertFlagRow(jdbcTemplate, DEMO_KEY, 30, 2L)
        // When
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 2L))
        assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 2L))
    }

    @Test
    @DisplayName("Redis에 있는 플래그를 조회하면 DB를 거치지 않고 Redis 값을 반환한다")
    fun `Redis에 있는 플래그를 조회하면 DB를 거치지 않고 Redis 값을 반환한다`() {
        // Given: DB에는 없고 Redis에만 있다.
        featureFlagRedisCache.putIfNewer(FeatureFlagState("demo-v2-rollout", 70, 5L))
        // When
        val state = featureFlagLocalCache.find("demo-v2-rollout")
        // Then
        assertThat(state).isEqualTo(FeatureFlagState("demo-v2-rollout", 70, 5L))
    }

    @Test
    @DisplayName("PUT이 커밋되면 Redis ff:flags와 내 L1에 새 version을 넣고 ff:changes로 변경을 발행한다")
    fun `PUT이 커밋되면 Redis ff_flags와 내 L1에 새 version을 넣고 ff_changes로 변경을 발행한다`() {
        FeatureFlagChangeSubscriber(connectionFactory, objectMapper).use { subscriber ->
            // Given
            mockMvc.put("/api/feature-flags/demo-v2-rollout") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"rolloutPercentage":30}"""
            }.andExpect { status { isOk() } }
            assertThat(subscriber.next()).isEqualTo(FeatureFlagChanged("demo-v2-rollout", 30, 0L, false))
            // When
            mockMvc.put("/api/feature-flags/demo-v2-rollout") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"rolloutPercentage":50}"""
            }.andExpect { status { isOk() } }
            // Then
            assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 1L))
            assertThat(redisTemplate.opsForHash<String, String>().hasKey("ff:flags", "demo-v2-rollout")).isTrue()
            assertThat(featureFlagLocalCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 50, 1L))
            assertThat(subscriber.next()).isEqualTo(FeatureFlagChanged("demo-v2-rollout", 50, 1L, false))
        }
    }

    @Test
    @DisplayName("DELETE가 커밋되면 Redis ff:flags에서 지우고 ff:changes로 삭제를 발행한다")
    fun `DELETE가 커밋되면 Redis ff_flags에서 지우고 ff_changes로 삭제를 발행한다`() {
        FeatureFlagChangeSubscriber(connectionFactory, objectMapper).use { subscriber ->
            // Given
            mockMvc.put("/api/feature-flags/demo-v2-rollout") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"rolloutPercentage":30}"""
            }.andExpect { status { isOk() } }
            assertThat(subscriber.next()).isNotNull()
            // When
            mockMvc.delete("/api/feature-flags/demo-v2-rollout").andExpect { status { isNoContent() } }
            // Then
            assertThat(featureFlagRedisCache.find(DEMO_KEY)).isNull()
            assertThat(redisTemplate.opsForHash<String, String>().hasKey("ff:flags", "demo-v2-rollout")).isFalse()
            val deleted = subscriber.next()
            assertThat(deleted).isNotNull()
            assertThat(deleted!!.flagKey).isEqualTo("demo-v2-rollout")
            assertThat(deleted.deleted).isTrue()
            assertThat(featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)).isFalse()
        }
    }
    @Test
    @DisplayName("삭제한 뒤 다시 만들면 version 0의 새 값이 Redis와 L1에 반영된다")
    fun `삭제한 뒤 다시 만들면 version 0의 새 값이 Redis와 L1에 반영된다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 50)
        featureFlagService.delete(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // When
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 70)
        // Then
        assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 70, 0L))
        assertThat(featureFlagLocalCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 70, 0L))
    }
}
