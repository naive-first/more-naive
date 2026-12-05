package com.naivefirst.morenaive.featureflag.api

import com.naivefirst.morenaive.featureflag.rollback.RedisWindowMetricsReader
import com.naivefirst.morenaive.featureflag.service.CreateFeatureFlagCommand
import com.naivefirst.morenaive.featureflag.service.FeatureFlagAdminService
import com.naivefirst.morenaive.featureflag.service.UpdateFeatureFlagCommand
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Feature Flag", description = "피쳐플래그 관리 및 메트릭 조회 API")
@RestController
@RequestMapping("/api/feature-flags")
class FeatureFlagController(
    private val adminService: FeatureFlagAdminService,
    private val metricsReader: RedisWindowMetricsReader,
) {
    @Operation(summary = "피쳐플래그 생성")
    @PostMapping
    fun create(@RequestBody request: CreateFeatureFlagRequest): ResponseEntity<FeatureFlagResponse> {
        val created = adminService.create(
            CreateFeatureFlagCommand(
                flagKey = request.flagKey,
                description = request.description,
                rolloutPercentage = request.rolloutPercentage,
                autoRollbackEnabled = request.autoRollbackEnabled,
                errorRateThreshold = request.errorRateThreshold,
                minSampleSize = request.minSampleSize,
                windowSeconds = request.windowSeconds,
            ),
        )
        return ResponseEntity.status(HttpStatus.CREATED).body(FeatureFlagResponse.from(created))
    }

    @Operation(summary = "피쳐플래그 목록 조회")
    @GetMapping
    fun list(): List<FeatureFlagResponse> = adminService.list().map(FeatureFlagResponse::from)

    @Operation(summary = "피쳐플래그 상세 조회")
    @GetMapping("/{flagKey}")
    fun get(@PathVariable flagKey: String): FeatureFlagResponse = FeatureFlagResponse.from(adminService.get(flagKey))

    @Operation(summary = "피쳐플래그 비율 및 정책 수정")
    @PutMapping("/{flagKey}")
    fun update(
        @PathVariable flagKey: String,
        @RequestBody request: UpdateFeatureFlagRequest,
    ): FeatureFlagResponse {
        val updated = adminService.update(
            flagKey = flagKey,
            command = UpdateFeatureFlagCommand(
                description = request.description,
                rolloutPercentage = request.rolloutPercentage,
                autoRollbackEnabled = request.autoRollbackEnabled,
                errorRateThreshold = request.errorRateThreshold,
                minSampleSize = request.minSampleSize,
                windowSeconds = request.windowSeconds,
            ),
        )
        return FeatureFlagResponse.from(updated)
    }

    @Operation(summary = "피쳐플래그 삭제")
    @DeleteMapping("/{flagKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable flagKey: String) {
        adminService.delete(flagKey)
    }

    @Operation(summary = "피쳐플래그 현재 윈도우 v2 메트릭 조회")
    @GetMapping("/{flagKey}/metrics")
    fun metrics(@PathVariable flagKey: String): FeatureFlagMetricsResponse {
        val flag = adminService.get(flagKey)
        val windowMetrics = metricsReader.readWindow(
            flagKey = flag.flagKey,
            windowSeconds = flag.windowSeconds,
            metricsResetAt = flag.metricsResetAt,
        )
        return FeatureFlagMetricsResponse.from(windowMetrics)
    }
}
