package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.application.port.FaultInjectionService
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.FaultConfig
import com.naivefirst.morenaive.featureflag.dto.FaultConfigDto
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/feature-flag/demo/fault")
class FaultInjectionController(
    private val faultInjectionService: FaultInjectionService,
    private val properties: FeatureFlagProperties,
) : FaultInjectionControllerDocs {
    @GetMapping
    override fun getFault(): FaultConfigDto {
        val config = faultInjectionService.getFaultConfig(properties.defaultFlagKey)
        return FaultConfigDto(failureRate = config.failureRate, latencyMs = config.latencyMs)
    }

    @PutMapping
    override fun updateFault(@RequestBody request: FaultConfigDto): FaultConfigDto {
        val updated = faultInjectionService.updateFaultConfig(
            flagKey = properties.defaultFlagKey,
            config = FaultConfig(failureRate = request.failureRate, latencyMs = request.latencyMs),
        )
        return FaultConfigDto(failureRate = updated.failureRate, latencyMs = updated.latencyMs)
    }
}
