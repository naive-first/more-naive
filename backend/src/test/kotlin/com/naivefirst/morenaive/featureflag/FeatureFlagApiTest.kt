package com.naivefirst.morenaive.featureflag

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagRedisCache
import com.naivefirst.morenaive.featureflag.cache.FeatureFlagState
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sql.DataSource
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
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.put

@SpringBootTest
@AutoConfigureMockMvc
@Import(FeatureFlagTestConfig::class)
class FeatureFlagApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    private val jdbcTemplate: JdbcTemplate,
    private val dataSource: DataSource,
    private val redisTemplate: StringRedisTemplate,
    private val connectionFactory: RedisConnectionFactory,
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val clock: MutableClock,
) {
    @BeforeEach
    fun setUp() {
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
    }

    @AfterEach
    fun tearDown() {
        resetFeatureFlags(jdbcTemplate, redisTemplate, featureFlagLocalCache)
    }

    @Test
    @DisplayName("없는 플래그에 비율 30을 PUT하면 200과 함께 version 0으로 생성한다")
    fun `없는 플래그에 비율 30을 PUT하면 200과 함께 version 0으로 생성한다`() {
        // Given
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        // When
        val body = readJson(putFlag(DEMO_KEY, """{"rolloutPercentage":30}"""))
        // Then
        assertThat(body.fieldNames().asSequence().toSet())
            .containsExactlyInAnyOrder("flagKey", "rolloutPercentage", "version", "createdAt", "updatedAt")
        assertThat(body["flagKey"].asText()).isEqualTo("demo-v2-rollout")
        assertThat(body["rolloutPercentage"].asInt()).isEqualTo(30)
        assertThat(body["version"].asLong()).isEqualTo(0L)
        assertThat(Instant.parse(body["createdAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"))
        assertThat(Instant.parse(body["updatedAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"))
        val row = jdbcTemplate.queryForMap("SELECT rollout_percentage, version FROM feature_flags WHERE flag_key = 'demo-v2-rollout'")
        assertThat(row["rollout_percentage"]).isEqualTo(30)
        assertThat(row["version"]).isEqualTo(0L)
    }

    @Test
    @DisplayName("있는 플래그에 비율 50을 PUT하면 version이 1 오르고 createdAt은 유지하며 updatedAt은 갱신한다")
    fun `있는 플래그에 비율 50을 PUT하면 version이 1 오르고 createdAt은 유지하며 updatedAt은 갱신한다`() {
        // Given
        clock.now = Instant.parse("2026-12-06T00:00:00Z")
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        clock.now = Instant.parse("2026-12-06T00:01:00Z")
        // When
        val body = readJson(putFlag(DEMO_KEY, """{"rolloutPercentage":50}"""))
        // Then
        assertThat(body["flagKey"].asText()).isEqualTo("demo-v2-rollout")
        assertThat(body["rolloutPercentage"].asInt()).isEqualTo(50)
        assertThat(body["version"].asLong()).isEqualTo(1L)
        assertThat(Instant.parse(body["createdAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"))
        assertThat(Instant.parse(body["updatedAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:01:00Z"))
    }

    @Test
    @DisplayName("같은 비율 30으로 다시 PUT해도 version이 1 오르고 변경을 발행한다")
    fun `같은 비율 30으로 다시 PUT해도 version이 1 오르고 변경을 발행한다`() {
        // Given
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        FeatureFlagChangeSubscriber(connectionFactory, objectMapper).use { subscriber ->
            // When
            val body = readJson(putFlag(DEMO_KEY, """{"rolloutPercentage":30}"""))
            // Then
            assertThat(body["rolloutPercentage"].asInt()).isEqualTo(30)
            assertThat(body["version"].asLong()).isEqualTo(1L)
            assertThat(subscriber.next()).isEqualTo(FeatureFlagChanged("demo-v2-rollout", 30, 1L, false))
            assertThat(featureFlagRedisCache.find(DEMO_KEY)).isEqualTo(FeatureFlagState("demo-v2-rollout", 30, 1L))
        }
    }

    @Test
    @DisplayName("플래그가 하나도 없으면 목록 조회는 200과 빈 배열을 반환한다")
    fun `플래그가 하나도 없으면 목록 조회는 200과 빈 배열을 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/feature-flags").andExpect {
            status { isOk() }
            content { json("[]", true) }
        }
    }

    @Test
    @DisplayName("목록 조회는 저장된 플래그를 flagKey 오름차순으로 반환한다")
    fun `목록 조회는 저장된 플래그를 flagKey 오름차순으로 반환한다`() {
        // Given
        insertFlagRow(jdbcTemplate, "zeta-flag", 10, 0L)
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        insertFlagRow(jdbcTemplate, "alpha-flag", 20, 0L)
        // When
        val body = readJson(mockMvc.get("/api/feature-flags"))
        // Then
        assertThat(body.map { it["flagKey"].asText() }).containsExactly("alpha-flag", "demo-v2-rollout", "zeta-flag")
        assertThat(body.map { it["rolloutPercentage"].asInt() }).containsExactly(20, 30, 10)
    }

    @Test
    @DisplayName("있는 플래그의 상세 조회는 200과 플래그를 반환한다")
    fun `있는 플래그의 상세 조회는 200과 플래그를 반환한다`() {
        // Given
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        // When
        val body = readJson(mockMvc.get("/api/feature-flags/demo-v2-rollout"))
        // Then
        assertThat(body["flagKey"].asText()).isEqualTo("demo-v2-rollout")
        assertThat(body["rolloutPercentage"].asInt()).isEqualTo(30)
        assertThat(body["version"].asLong()).isEqualTo(0L)
        assertThat(Instant.parse(body["createdAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"))
        assertThat(Instant.parse(body["updatedAt"].asText())).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"))
    }

    @Test
    @DisplayName("저장되지 않은 플래그의 상세 조회는 404와 message를 반환한다")
    fun `저장되지 않은 플래그의 상세 조회는 404와 message를 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/feature-flags/demo-v2-rollout").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
    }

    @Test
    @DisplayName("있는 플래그를 DELETE하면 204이고 DB에서 지운다")
    fun `있는 플래그를 DELETE하면 204이고 DB에서 지운다`() {
        // Given
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        // When
        mockMvc.delete("/api/feature-flags/demo-v2-rollout").andExpect {
            status { isNoContent() }
            content { string("") }
        }
        // Then
        assertThat(flagRowCount()).isZero()
        mockMvc.get("/api/feature-flags/demo-v2-rollout").andExpect { status { isNotFound() } }
    }

    @Test
    @DisplayName("없는 플래그를 DELETE해도 204를 반환한다")
    fun `없는 플래그를 DELETE해도 204를 반환한다`() {
        // Given / When / Then
        mockMvc.delete("/api/feature-flags/demo-v2-rollout").andExpect { status { isNoContent() } }
        assertThat(flagRowCount()).isZero()
    }

    @Test
    @DisplayName("enum에 없는 키 foo로 PUT하면 404이고 행을 만들지 않는다")
    fun `enum에 없는 키 foo로 PUT하면 404이고 행을 만들지 않는다`() {
        // Given / When / Then
        putFlag("foo", """{"rolloutPercentage":30}""").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
        assertThat(flagRowCount()).isZero()
    }

    @Test
    @DisplayName("enum에 없는 키 foo로 GET하면 404를 반환한다")
    fun `enum에 없는 키 foo로 GET하면 404를 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/feature-flags/foo").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
    }

    @Test
    @DisplayName("enum에 없는 키 foo로 DELETE하면 404이고 다른 플래그를 지우지 않는다")
    fun `enum에 없는 키 foo로 DELETE하면 404이고 다른 플래그를 지우지 않는다`() {
        // Given
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        // When / Then
        mockMvc.delete("/api/feature-flags/foo").andExpect {
            status { isNotFound() }
            jsonPath("$.message") { isNotEmpty() }
        }
        assertThat(flagRowCount()).isEqualTo(1L)
    }

    @Test
    @DisplayName("비율 150을 PUT하면 DB CHECK 위반으로 500이 되고 행을 만들지 않는다")
    fun `비율 150을 PUT하면 DB CHECK 위반으로 500이 되고 행을 만들지 않는다`() {
        // Given / When
        val outcome = runCatching { putFlag(DEMO_KEY, """{"rolloutPercentage":150}""").andReturn().response.status }
        // Then
        assertServerError(outcome, ::isCheckViolation)
        assertThat(flagRowCount()).isZero()
    }

    @Test
    @DisplayName("비율 -1을 PUT하면 DB CHECK 위반으로 500이 되고 행을 만들지 않는다")
    fun `비율 -1을 PUT하면 DB CHECK 위반으로 500이 되고 행을 만들지 않는다`() {
        // Given / When
        val outcome = runCatching { putFlag(DEMO_KEY, """{"rolloutPercentage":-1}""").andReturn().response.status }
        // Then
        assertServerError(outcome, ::isCheckViolation)
        assertThat(flagRowCount()).isZero()
    }

    @Test
    @DisplayName("다른 트랜잭션이 먼저 같은 플래그를 수정해 커밋하면 PUT은 @Version 충돌로 500이 된다")
    fun `다른 트랜잭션이 먼저 같은 플래그를 수정해 커밋하면 PUT은 @Version 충돌로 500이 된다`() {
        // Given
        putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andExpect { status { isOk() } }
        dataSource.connection.use { other ->
            other.autoCommit = false
            other.prepareStatement("UPDATE feature_flags SET rollout_percentage = 40, version = version + 1 WHERE flag_key = 'demo-v2-rollout'")
                .use { it.executeUpdate() }
            // When
            val request = CompletableFuture.supplyAsync {
                runCatching { putFlag(DEMO_KEY, """{"rolloutPercentage":50}""").andReturn().response.status }
            }
            awaitLockWait(jdbcTemplate, request)
            other.commit()
            val outcome = request.get(10, TimeUnit.SECONDS)
            // Then
            assertServerError(outcome, ::isOptimisticLockConflict)
        }
        val row = jdbcTemplate.queryForMap("SELECT rollout_percentage, version FROM feature_flags WHERE flag_key = 'demo-v2-rollout'")
        assertThat(row["rollout_percentage"]).isEqualTo(40)
        assertThat(row["version"]).isEqualTo(1L)
    }

    @Test
    @DisplayName("다른 트랜잭션이 먼저 같은 키로 생성해 커밋하면 PUT은 PK 중복으로 500이 된다")
    fun `다른 트랜잭션이 먼저 같은 키로 생성해 커밋하면 PUT은 PK 중복으로 500이 된다`() {
        // Given
        dataSource.connection.use { other ->
            other.autoCommit = false
            insertFlagRow(other, DEMO_KEY, 10, 0L)
            // When
            val request = CompletableFuture.supplyAsync {
                runCatching { putFlag(DEMO_KEY, """{"rolloutPercentage":30}""").andReturn().response.status }
            }
            awaitLockWait(jdbcTemplate, request)
            other.commit()
            val outcome = request.get(10, TimeUnit.SECONDS)
            // Then
            assertServerError(outcome, ::isDuplicateKey)
        }
        val row = jdbcTemplate.queryForMap("SELECT rollout_percentage, version FROM feature_flags WHERE flag_key = 'demo-v2-rollout'")
        assertThat(row["rollout_percentage"]).isEqualTo(10)
        assertThat(row["version"]).isEqualTo(0L)
    }

    private fun putFlag(flagKey: String, json: String): ResultActionsDsl =
        mockMvc.put("/api/feature-flags/$flagKey") {
            contentType = MediaType.APPLICATION_JSON
            content = json
        }

    private fun readJson(result: ResultActionsDsl): JsonNode {
        val body = result.andExpect { status { isOk() } }.andReturn().response.contentAsString
        return objectMapper.readTree(body)
    }

    private fun flagRowCount(): Long {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM feature_flags", Long::class.java)!!
    }

    private fun assertServerError(outcome: Result<Int>, expectedCause: (Throwable) -> Boolean) {
        outcome.fold(
            onSuccess = { status -> assertThat(status).isEqualTo(500) },
            onFailure = { error ->
                assertThat(expectedCause(error)).describedAs("예상한 DB 오류가 원인이어야 한다: %s", error).isTrue()
            },
        )
    }
}
