package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.application.FeatureFlagEvaluationService
import com.naivefirst.morenaive.featureflag.application.port.FaultInjectionService
import com.naivefirst.morenaive.featureflag.application.port.FeatureFlagMetricsRecorder
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.RouteVersion
import com.naivefirst.morenaive.featureflag.domain.SimulatedV2FailureException
import com.naivefirst.morenaive.featureflag.dto.DemoResponse
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Clock

@RestController
@RequestMapping("/api/feature-flag/demo")
class DemoController(
    private val evaluationService: FeatureFlagEvaluationService,
    private val faultInjectionService: FaultInjectionService,
    private val metricsRecorder: FeatureFlagMetricsRecorder,
    private val properties: FeatureFlagProperties,
    private val clock: Clock,
) : DemoControllerDocs {
    @GetMapping
    override fun demo(): DemoResponse {
        val flagKey = properties.defaultFlagKey
        val version = evaluationService.evaluate(flagKey)
        if (version == RouteVersion.V1) {
            return DemoResponse(version = version.label, servedAt = clock.instant())
        }

        return try {
            faultInjectionService.applyFaultIfConfigured(flagKey)
            metricsRecorder.recordV2Success(flagKey)
            DemoResponse(version = version.label, servedAt = clock.instant())
        } catch (ex: SimulatedV2FailureException) {
            metricsRecorder.recordV2Failure(flagKey)
            throw ex
        }
    }
}
