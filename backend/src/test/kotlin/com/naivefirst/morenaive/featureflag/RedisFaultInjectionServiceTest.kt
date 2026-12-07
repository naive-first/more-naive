package com.naivefirst.morenaive.featureflag

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.domain.FaultConfig
import com.naivefirst.morenaive.featureflag.domain.SimulatedV2FailureException
import com.naivefirst.morenaive.featureflag.infrastructure.out.RedisFaultInjectionService
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.data.redis.core.StringRedisTemplate

class RedisFaultInjectionServiceTest {
    private val service = RedisFaultInjectionService(StringRedisTemplate(), ObjectMapper())

    @Test
    @DisplayName("failureRate 0.0은 통과하고 1.0은 항상 SimulatedV2FailureException을 던진다")
    fun `applies boundary failure rates`() {
        assertThatCode { service.applyFault(FaultConfig(failureRate = 0.0, latencyMs = 0)) }
            .doesNotThrowAnyException()

        assertThatThrownBy { service.applyFault(FaultConfig(failureRate = 1.0, latencyMs = 0)) }
            .isInstanceOf(SimulatedV2FailureException::class.java)
    }

    @Test
    @DisplayName("부분 failureRate는 난수가 failureRate 미만일 때만 장애를 발생시킨다")
    fun `applies fractional failure rate`() {
        assertThatThrownBy { service.applyFault(FaultConfig(failureRate = 0.3, latencyMs = 0)) { 0.29 } }
            .isInstanceOf(SimulatedV2FailureException::class.java)

        assertThatCode { service.applyFault(FaultConfig(failureRate = 0.3, latencyMs = 0)) { 0.30 } }
            .doesNotThrowAnyException()
    }
}
