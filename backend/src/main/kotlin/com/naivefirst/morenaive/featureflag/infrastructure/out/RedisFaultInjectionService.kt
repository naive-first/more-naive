package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.fasterxml.jackson.databind.ObjectMapper
import com.naivefirst.morenaive.featureflag.application.port.FaultInjectionService
import com.naivefirst.morenaive.featureflag.domain.FaultConfig
import com.naivefirst.morenaive.featureflag.domain.InvalidFeatureFlagRequestException
import com.naivefirst.morenaive.featureflag.domain.SimulatedV2FailureException
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service
import java.util.concurrent.ThreadLocalRandom

@Service
class RedisFaultInjectionService(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) : FaultInjectionService {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun getFaultConfig(flagKey: String): FaultConfig {
        return try {
            val raw = redisTemplate.opsForValue().get(faultKey(flagKey)) ?: return FaultConfig.NONE
            objectMapper.readValue(raw, FaultConfig::class.java)
        } catch (ex: Exception) {
            log.warn("Failed to read fault config for flag={}: {}", flagKey, ex.message)
            FaultConfig.NONE
        }
    }

    override fun updateFaultConfig(flagKey: String, config: FaultConfig): FaultConfig {
        validate(config)
        try {
            val payload = objectMapper.writeValueAsString(config)
            redisTemplate.opsForValue().set(faultKey(flagKey), payload)
        } catch (ex: Exception) {
            log.warn("Failed to update fault config for flag={}: {}", flagKey, ex.message)
        }
        return config
    }

    override fun deleteFaultConfig(flagKey: String) {
        try {
            redisTemplate.delete(faultKey(flagKey))
        } catch (ex: Exception) {
            log.warn("Failed to delete fault config for flag={}: {}", flagKey, ex.message)
        }
    }

    override fun applyFaultIfConfigured(flagKey: String) {
        val config = getFaultConfig(flagKey)
        applyFault(config)
    }

    internal fun applyFault(
        config: FaultConfig,
        randomDoubleSupplier: () -> Double = { ThreadLocalRandom.current().nextDouble() },
    ) {
        if (config.latencyMs > 0) {
            try {
                Thread.sleep(config.latencyMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        if (config.failureRate > 0.0 && (config.failureRate >= 1.0 || randomDoubleSupplier() < config.failureRate)) {
            throw SimulatedV2FailureException()
        }
    }

    private fun validate(config: FaultConfig) {
        if (config.failureRate.isNaN() || config.failureRate < 0.0 || config.failureRate > 1.0) {
            throw InvalidFeatureFlagRequestException("failureRate must be between 0.0 and 1.0")
        }
        if (config.latencyMs < 0L || config.latencyMs > 10_000L) {
            throw InvalidFeatureFlagRequestException("latencyMs must be between 0 and 10000")
        }
    }

    companion object {
        fun faultKey(flagKey: String): String = "ff:fault:$flagKey"
    }
}
