package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.infrastructure.out.RedisWindowMetricsReader
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class RedisWindowMetricsReaderTest {
    private val reader = RedisWindowMetricsReader(
        redisTemplate = StringRedisTemplate(),
        clock = Clock.fixed(Instant.ofEpochSecond(1000), ZoneOffset.UTC),
    )

    @Test
    @DisplayName("metricsResetAt이 윈도우 시작보다 오래전이면 windowSeconds 기준 시작 초를 사용한다")
    fun `uses window start when reset was long ago`() {
        val start = reader.computeStartEpochSecond(
            nowEpochSec = 1000L,
            windowSeconds = 10,
            metricsResetAt = Instant.ofEpochSecond(500L),
        )
        assertThat(start).isEqualTo(991L)
    }

    @Test
    @DisplayName("metricsResetAt이 최근이면 직전 장애 버킷을 제외해 재활성화 직후 재롤백 루프를 막는다")
    fun `excludes buckets before metricsResetAt including same second with sub-second nanos`() {
        val exactSecondReset = reader.computeStartEpochSecond(
            nowEpochSec = 1000L,
            windowSeconds = 10,
            metricsResetAt = Instant.ofEpochSecond(996L, 0),
        )
        assertThat(exactSecondReset).isEqualTo(996L)

        val midSecondReset = reader.computeStartEpochSecond(
            nowEpochSec = 1000L,
            windowSeconds = 10,
            metricsResetAt = Instant.ofEpochSecond(996L, 250_000_000),
        )
        assertThat(midSecondReset).isEqualTo(997L)
    }
}
