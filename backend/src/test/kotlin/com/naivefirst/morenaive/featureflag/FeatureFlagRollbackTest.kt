package com.naivefirst.morenaive.featureflag

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.jdbc.core.JdbcTemplate

@SpringBootTest
@Import(FeatureFlagTestConfig::class)
class FeatureFlagRollbackTest @Autowired constructor(
    private val featureFlagService: FeatureFlagService,
    private val objectMapper: ObjectMapper,
    private val jdbcTemplate: JdbcTemplate,
    private val dataSource: DataSource,
    private val redisTemplate: StringRedisTemplate,
    private val connectionFactory: RedisConnectionFactory,
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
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
    @DisplayName("비율 30인 플래그를 롤백하면 0으로 저장하고 Redis와 ff:changes로 전파하며 true를 반환한다")
    fun `비율 30인 플래그를 롤백하면 0으로 저장하고 Redis와 ff_changes로 전파하며 true를 반환한다`() {
        FeatureFlagChangeSubscriber(connectionFactory, objectMapper).use { subscriber ->
            // Given
            featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
            assertThat(subscriber.next()).isNotNull()
            // When
            val rolledBack = featureFlagService.rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
            // Then
            assertThat(rolledBack).isTrue()
            assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 0, "version" to 1L))
            assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 0, 1L))
            assertThat(featureFlagLocalCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 0, 1L))
            assertThat(subscriber.next()).isEqualTo(FeatureFlagChanged("demo-v2-rollout", 0, 1L, false))
        }
    }

    @Test
    @DisplayName("이미 비율 0인 플래그를 롤백하면 DB는 그대로 두고 현재 값을 다시 전파하며 false를 반환한다")
    fun `이미 비율 0인 플래그를 롤백하면 DB는 그대로 두고 현재 값을 다시 전파하며 false를 반환한다`() {
        FeatureFlagChangeSubscriber(connectionFactory, objectMapper).use { subscriber ->
            // Given
            featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 0)
            assertThat(subscriber.next()).isNotNull()
            // When
            val rolledBack = featureFlagService.rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
            // Then
            assertThat(rolledBack).isFalse()
            assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 0, "version" to 0L))
            assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 0, 0L))
            assertThat(subscriber.next()).isEqualTo(FeatureFlagChanged("demo-v2-rollout", 0, 0L, false))
        }
    }

    @Test
    @DisplayName("플래그가 없으면 롤백은 행을 만들지 않고 false를 반환한다")
    fun `플래그가 없으면 롤백은 행을 만들지 않고 false를 반환한다`() {
        // Given: feature_flags가 비어 있다.
        // When
        val rolledBack = featureFlagService.rollback(FeatureFlagKey.DEMO_V2_ROLLOUT)
        // Then
        assertThat(rolledBack).isFalse()
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM feature_flags", Long::class.java)).isZero()
        assertThat(featureFlagRedisCache.find(DEMO_KEY)).isNull()
    }

    @Test
    @DisplayName("롤백 중 다른 트랜잭션이 먼저 수정해 @Version이 충돌하면 false를 반환하고 그쪽 값을 남긴다")
    fun `롤백 중 다른 트랜잭션이 먼저 수정해 @Version이 충돌하면 false를 반환하고 그쪽 값을 남긴다`() {
        // Given
        featureFlagService.upsert(FeatureFlagKey.DEMO_V2_ROLLOUT, 30)
        dataSource.connection.use { other ->
            other.autoCommit = false
            other.prepareStatement("UPDATE feature_flags SET rollout_percentage = 40, version = version + 1 WHERE flag_key = 'demo-v2-rollout'")
                .use { it.executeUpdate() }
            // When
            val rollback = CompletableFuture.supplyAsync { featureFlagService.rollback(FeatureFlagKey.DEMO_V2_ROLLOUT) }
            awaitLockWait(jdbcTemplate, rollback)
            other.commit()
            // Then
            assertThat(rollback.get(10, TimeUnit.SECONDS)).isFalse()
        }
        assertThat(flagRow()).isEqualTo(mapOf<String, Any>("rollout_percentage" to 40, "version" to 1L))
    }

    private fun flagRow(): Map<String, Any?> =
        jdbcTemplate.queryForMap("SELECT rollout_percentage, version FROM feature_flags WHERE flag_key = 'demo-v2-rollout'")
}
