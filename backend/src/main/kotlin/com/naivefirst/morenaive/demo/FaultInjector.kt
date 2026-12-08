package com.naivefirst.morenaive.demo

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import kotlin.random.Random

@Component
class FaultInjector(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
    private val random: Random,
) {
    @Volatile
    private var currentSettings = FaultSettings()

    fun apply() {
        val faultSettings = currentSettings
        val latencyMs = faultSettings.latencyMs.coerceIn(0, MAX_LATENCY_MS)
        if (latencyMs > 0) {
            Thread.sleep(latencyMs)
        }
        if (random.nextDouble() < faultSettings.failureRate) {
            throw V2FailureException()
        }
    }

    fun get(): FaultSettings {
        val json = redisTemplate.opsForValue().get(REDIS_KEY) ?: return FaultSettings()
        return objectMapper.readValue(json, FaultSettings::class.java)
    }

    fun update(faultSettings: FaultSettings): FaultSettings {
        redisTemplate.opsForValue().set(REDIS_KEY, objectMapper.writeValueAsString(faultSettings))
        currentSettings = faultSettings
        return faultSettings
    }

    fun refresh() {
        try {
            currentSettings = get()
        } catch (exception: Exception) {
            log.warn("Fault settings refresh failed, keeping {}", currentSettings, exception)
        }
    }

    companion object {
        const val REDIS_KEY = "ff:demo:fault"
        private const val MAX_LATENCY_MS = 10_000L
        private val log = LoggerFactory.getLogger(FaultInjector::class.java)
    }
}
