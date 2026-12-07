package com.naivefirst.morenaive.demo.web

import com.naivefirst.morenaive.demo.FaultInjector
import com.naivefirst.morenaive.demo.V2FailureException
import com.naivefirst.morenaive.demo.V2ResultRecorder
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/demo")
class DemoController(
    private val featureFlagService: FeatureFlagService,
    private val faultInjector: FaultInjector,
    private val v2ResultRecorder: V2ResultRecorder,
) : DemoControllerDocs {
    @GetMapping
    override fun demo(): ResponseEntity<Any> {
        if (!featureFlagService.isEnabled(DEMO_FLAG)) {
            return ResponseEntity.ok(DemoResponse(V1))
        }
        try {
            faultInjector.apply()
        } catch (exception: V2FailureException) {
            v2ResultRecorder.failure(DEMO_FLAG)
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(DemoErrorResponse("v2 failed", V2))
        }
        v2ResultRecorder.success(DEMO_FLAG)
        return ResponseEntity.ok(DemoResponse(V2))
    }

    companion object {
        private val DEMO_FLAG = FeatureFlagKey.DEMO_V2_ROLLOUT
        private const val V1 = "v1"
        private const val V2 = "v2"
    }
}
