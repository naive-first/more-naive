package com.naivefirst.morenaive.demo

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.put

@SpringBootTest
@AutoConfigureMockMvc
class DemoFaultApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val redisTemplate: StringRedisTemplate,
    private val faultInjector: FaultInjector,
) {
    @BeforeEach
    fun setUp() {
        redisTemplate.delete("ff:demo:fault")
    }

    @AfterEach
    fun tearDown() {
        runCatching { faultInjector.update(FaultSettings()) }
        redisTemplate.delete("ff:demo:fault")
    }

    @Test
    @DisplayName("장애 설정을 PUT하면 200과 설정을 반환하고 ff:demo:fault에 저장한다")
    fun `장애 설정을 PUT하면 200과 설정을 반환하고 ff_demo_fault에 저장한다`() {
        // Given / When
        val result = putFault("""{"failureRate":0.5,"latencyMs":200}""")
        // Then
        result.andExpect {
            status { isOk() }
            content { json("""{"failureRate":0.5,"latencyMs":200}""", true) }
        }
        assertThat(redisTemplate.hasKey("ff:demo:fault")).isTrue()
    }

    @Test
    @DisplayName("장애 설정을 PUT한 뒤 GET하면 같은 설정을 반환한다")
    fun `장애 설정을 PUT한 뒤 GET하면 같은 설정을 반환한다`() {
        // Given
        putFault("""{"failureRate":0.5,"latencyMs":200}""").andExpect { status { isOk() } }
        // When / Then
        mockMvc.get("/api/demo/fault").andExpect {
            status { isOk() }
            content { json("""{"failureRate":0.5,"latencyMs":200}""", true) }
        }
    }

    @Test
    @DisplayName("장애 설정을 한 적이 없으면 GET은 실패율 0.0과 지연 0을 반환한다")
    fun `장애 설정을 한 적이 없으면 GET은 실패율 0점0과 지연 0을 반환한다`() {
        // Given / When / Then
        mockMvc.get("/api/demo/fault").andExpect {
            status { isOk() }
            content { json("""{"failureRate":0.0,"latencyMs":0}""", true) }
        }
    }

    @Test
    @DisplayName("장애 설정은 값을 검증하지 않아 실패율 2.0과 지연 -100도 200으로 저장한다")
    fun `장애 설정은 값을 검증하지 않아 실패율 2점0과 지연 -100도 200으로 저장한다`() {
        // Given / When
        val result = putFault("""{"failureRate":2.0,"latencyMs":-100}""")
        // Then
        result.andExpect {
            status { isOk() }
            content { json("""{"failureRate":2.0,"latencyMs":-100}""", true) }
        }
        mockMvc.get("/api/demo/fault").andExpect {
            content { json("""{"failureRate":2.0,"latencyMs":-100}""", true) }
        }
    }

    private fun putFault(json: String): ResultActionsDsl =
        mockMvc.put("/api/demo/fault") {
            contentType = MediaType.APPLICATION_JSON
            content = json
        }
}
