package com.naivefirst.morenaive.featureflag.api

import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.demo.FaultConfig
import com.naivefirst.morenaive.featureflag.demo.FaultInjectionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Feature Flag Demo", description = "v2 장애 주입 제어 API")
@RestController
@RequestMapping("/api/demo/fault")
class FaultInjectionController(
    private val faultInjectionService: FaultInjectionService,
    private val properties: FeatureFlagProperties,
) {
    @Operation(summary = "현재 v2 장애 주입 설정 조회")
    @GetMapping
    fun getFault(): FaultConfigDto {
        val config = faultInjectionService.getFaultConfig(properties.defaultFlagKey)
        return FaultConfigDto(failureRate = config.failureRate, latencyMs = config.latencyMs)
    }

    @Operation(summary = "v2 장애 주입 설정 수정")
    @PutMapping
    fun updateFault(@RequestBody request: FaultConfigDto): FaultConfigDto {
        val updated = faultInjectionService.updateFaultConfig(
            flagKey = properties.defaultFlagKey,
            config = FaultConfig(failureRate = request.failureRate, latencyMs = request.latencyMs),
        )
        return FaultConfigDto(failureRate = updated.failureRate, latencyMs = updated.latencyMs)
    }
}
