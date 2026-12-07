package com.naivefirst.morenaive.demo.web

import com.naivefirst.morenaive.demo.FaultInjector
import com.naivefirst.morenaive.demo.FaultSettings
import com.naivefirst.morenaive.demo.V2FailureException
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsRecorder
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/demo")
class DemoController(
    private val featureFlagService: FeatureFlagService,
    private val faultInjector: FaultInjector,
    private val featureFlagMetricsRecorder: FeatureFlagMetricsRecorder,
) : DemoControllerDocs {
    @GetMapping
    override fun demo(): ResponseEntity<Any> {
        if (!featureFlagService.isEnabled(DEMO_FLAG)) {
            return ResponseEntity.ok(DemoResponse(V1))
        }
        try {
            faultInjector.apply()
        } catch (exception: V2FailureException) {
            featureFlagMetricsRecorder.recordFailure(DEMO_FLAG)
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(DemoErrorResponse("v2 failed", V2))
        }
        featureFlagMetricsRecorder.recordSuccess(DEMO_FLAG)
        return ResponseEntity.ok(DemoResponse(V2))
    }

    @GetMapping("/fault")
    override fun getFault(): FaultSettingsResponse {
        return FaultSettingsResponse.from(faultInjector.get())
    }

    @PutMapping("/fault")
    override fun updateFault(@RequestBody request: FaultSettingsRequest): FaultSettingsResponse {
        val faultSettings = faultInjector.update(FaultSettings(request.failureRate, request.latencyMs))
        return FaultSettingsResponse.from(faultSettings)
    }

    companion object {
        private val DEMO_FLAG = FeatureFlagKey.DEMO_V2_ROLLOUT
        private const val V1 = "v1"
        private const val V2 = "v2"
    }
}
