package com.naivefirst.morenaive.demo

import com.fasterxml.jackson.databind.ObjectMapper
import kotlin.random.Random
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.AdditionalAnswers.delegatesTo
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.redis.RedisConnectionFailureException
import org.springframework.data.redis.connection.RedisConnectionFactory
import org.springframework.data.redis.core.StringRedisTemplate

@SpringBootTest
class FaultInjectorTest @Autowired constructor(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
    private val connectionFactory: RedisConnectionFactory,
) {
    @BeforeEach
    @AfterEach
    fun clean() {
        redisTemplate.delete("ff:demo:fault")
    }

    @Test
    @DisplayName("실패율 0.0이고 난수가 0.0이면 성공한다")
    fun `실패율 0점0이고 난수가 0점0이면 성공한다`() {
        // Given
        val faultInjector = faultInjector(0.0)
        faultInjector.update(FaultSettings(0.0, 0L))
        // When / Then
        assertThatCode { faultInjector.apply() }.doesNotThrowAnyException()
    }

    @Test
    @DisplayName("실패율 0.5이고 난수가 0.49이면 실패한다")
    fun `실패율 0점5이고 난수가 0점49이면 실패한다`() {
        // Given
        val faultInjector = faultInjector(0.49)
        faultInjector.update(FaultSettings(0.5, 0L))
        // When / Then
        assertThatThrownBy { faultInjector.apply() }.isInstanceOf(V2FailureException::class.java)
    }

    @Test
    @DisplayName("실패율 0.5이고 난수가 0.5이면 성공한다")
    fun `실패율 0점5이고 난수가 0점5이면 성공한다`() {
        // Given
        val faultInjector = faultInjector(0.5)
        faultInjector.update(FaultSettings(0.5, 0L))
        // When / Then
        assertThatCode { faultInjector.apply() }.doesNotThrowAnyException()
    }

    @Test
    @DisplayName("실패율 1.0이고 난수가 0.99이면 실패한다")
    fun `실패율 1점0이고 난수가 0점99이면 실패한다`() {
        // Given
        val faultInjector = faultInjector(0.99)
        faultInjector.update(FaultSettings(1.0, 0L))
        // When / Then
        assertThatThrownBy { faultInjector.apply() }.isInstanceOf(V2FailureException::class.java)
    }

    @Test
    @DisplayName("지연 100ms에 실패율 0.0이면 100ms 이상 기다린 뒤 성공한다")
    fun `지연 100ms에 실패율 0점0이면 100ms 이상 기다린 뒤 성공한다`() {
        // Given
        val faultInjector = faultInjector(0.0)
        faultInjector.update(FaultSettings(0.0, 100L))
        val startedAt = System.nanoTime()
        // When
        assertThatCode { faultInjector.apply() }.doesNotThrowAnyException()
        // Then
        assertThat((System.nanoTime() - startedAt) / 1_000_000).isGreaterThanOrEqualTo(100L)
    }

    @Test
    @DisplayName("지연 100ms에 실패율 1.0이면 100ms 이상 기다린 뒤 실패한다")
    fun `지연 100ms에 실패율 1점0이면 100ms 이상 기다린 뒤 실패한다`() {
        // Given
        val faultInjector = faultInjector(0.99)
        faultInjector.update(FaultSettings(1.0, 100L))
        val startedAt = System.nanoTime()
        // When
        assertThatThrownBy { faultInjector.apply() }.isInstanceOf(V2FailureException::class.java)
        // Then
        assertThat((System.nanoTime() - startedAt) / 1_000_000).isGreaterThanOrEqualTo(100L)
    }

    @Test
    @DisplayName("설정한 적이 없으면 장애 설정 조회는 실패율 0.0과 지연 0을 반환한다")
    fun `설정한 적이 없으면 장애 설정 조회는 실패율 0점0과 지연 0을 반환한다`() {
        // Given
        val faultInjector = faultInjector(0.0)
        // When
        val faultSettings = faultInjector.get()
        // Then
        assertThat(faultSettings).isEqualTo(FaultSettings(0.0, 0L))
    }

    @Test
    @DisplayName("장애 설정을 바꾸면 ff:demo:fault에 저장하고 바꾼 설정을 반환한다")
    fun `장애 설정을 바꾸면 ff_demo_fault에 저장하고 바꾼 설정을 반환한다`() {
        // Given
        val faultInjector = faultInjector(0.0)
        // When
        val faultSettings = faultInjector.update(FaultSettings(0.5, 200L))
        // Then
        assertThat(faultSettings).isEqualTo(FaultSettings(0.5, 200L))
        assertThat(redisTemplate.hasKey("ff:demo:fault")).isTrue()
    }

    @Test
    @DisplayName("다른 서버가 바꾼 장애 설정을 조회하면 Redis의 현재 설정을 반환한다")
    fun `다른 서버가 바꾼 장애 설정을 조회하면 Redis의 현재 설정을 반환한다`() {
        // Given
        val otherServer = faultInjector(0.0)
        val thisServer = faultInjector(0.0)
        otherServer.update(FaultSettings(0.5, 200L))
        // When
        val faultSettings = thisServer.get()
        // Then
        assertThat(faultSettings).isEqualTo(FaultSettings(0.5, 200L))
    }

    @Test
    @DisplayName("다른 서버가 실패율 1.0으로 바꾸면 refresh 뒤 이 서버도 v2를 실패시킨다")
    fun `다른 서버가 실패율 1점0으로 바꾸면 refresh 뒤 이 서버도 v2를 실패시킨다`() {
        // Given
        val otherServer = faultInjector(0.0)
        val thisServer = faultInjector(0.99)
        otherServer.update(FaultSettings(1.0, 0L))
        // When
        thisServer.refresh()
        // Then
        assertThatThrownBy { thisServer.apply() }.isInstanceOf(V2FailureException::class.java)
    }

    @Test
    @DisplayName("Redis 장애로 refresh가 실패하면 예외 없이 마지막으로 읽은 장애 설정을 유지한다")
    fun `Redis 장애로 refresh가 실패하면 예외 없이 마지막으로 읽은 장애 설정을 유지한다`() {
        // Given
        val otherServer = faultInjector(0.0)
        val switchableFactory = mock(RedisConnectionFactory::class.java, delegatesTo<RedisConnectionFactory>(connectionFactory))
        val thisServer = FaultInjector(StringRedisTemplate(switchableFactory), objectMapper, FixedRandom(0.99))
        otherServer.update(FaultSettings(1.0, 0L))
        thisServer.refresh()
        doThrow(RedisConnectionFailureException("redis down")).`when`(switchableFactory).connection
        doThrow(RedisConnectionFailureException("redis down")).`when`(switchableFactory).clusterConnection
        // When
        assertThatCode { thisServer.refresh() }.doesNotThrowAnyException()
        // Then
        assertThatThrownBy { thisServer.apply() }.isInstanceOf(V2FailureException::class.java)
    }

    private fun faultInjector(randomValue: Double): FaultInjector {
        return FaultInjector(redisTemplate, objectMapper, FixedRandom(randomValue))
    }

    private class FixedRandom(private val value: Double) : Random() {
        override fun nextBits(bitCount: Int): Int {
            return 0
        }

        override fun nextDouble(): Double {
            return value
        }
    }
}
