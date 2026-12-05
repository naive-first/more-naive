package com.naivefirst.morenaive.featureflag.demo

import com.naivefirst.morenaive.featureflag.api.DemoResponse
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.RouteVersion
import com.naivefirst.morenaive.featureflag.rollback.FeatureFlagMetricsRecorder
import com.naivefirst.morenaive.featureflag.service.FeatureFlagEvaluationService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Clock

@Tag(name = "Feature Flag Demo", description = "v1/v2 비율 라우팅 대상 데모 API")
@RestController
@RequestMapping("/api/demo")
class DemoController(
    private val evaluationService: FeatureFlagEvaluationService,
    private val faultInjectionService: FaultInjectionService,
    private val metricsRecorder: FeatureFlagMetricsRecorder,
    private val properties: FeatureFlagProperties,
    private val clock: Clock,
) {
    @Operation(
        summary = "v1/v2 분기 데모 요청",
        description = "서버 내부 플래그 설정에 따라 v1 또는 v2로 라우팅합니다. v2 장애 시 폴백 없이 503을 반환합니다.",
    )
    @GetMapping
    fun demo(): DemoResponse {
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
