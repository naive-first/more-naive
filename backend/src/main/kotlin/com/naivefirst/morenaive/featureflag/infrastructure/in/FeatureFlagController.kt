package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.application.CreateFeatureFlagCommand
import com.naivefirst.morenaive.featureflag.application.FeatureFlagAdminService
import com.naivefirst.morenaive.featureflag.application.UpdateFeatureFlagCommand
import com.naivefirst.morenaive.featureflag.dto.CreateFeatureFlagRequest
import com.naivefirst.morenaive.featureflag.dto.FeatureFlagMetricsResponse
import com.naivefirst.morenaive.featureflag.dto.FeatureFlagResponse
import com.naivefirst.morenaive.featureflag.dto.UpdateFeatureFlagRequest
import com.naivefirst.morenaive.featureflag.infrastructure.out.RedisWindowMetricsReader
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

@RestController
@RequestMapping("/api/feature-flag/flags")
class FeatureFlagController(
    private val adminService: FeatureFlagAdminService,
    private val metricsReader: RedisWindowMetricsReader,
) : FeatureFlagControllerDocs {
    @PostMapping
    override fun create(@RequestBody request: CreateFeatureFlagRequest): ResponseEntity<FeatureFlagResponse> {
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

    @GetMapping
    override fun list(): List<FeatureFlagResponse> = adminService.list().map(FeatureFlagResponse::from)

    @GetMapping("/{flagKey}")
    override fun get(@PathVariable flagKey: String): FeatureFlagResponse = FeatureFlagResponse.from(adminService.get(flagKey))

    @PutMapping("/{flagKey}")
    override fun update(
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

    @DeleteMapping("/{flagKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun delete(@PathVariable flagKey: String) {
        adminService.delete(flagKey)
    }

    @GetMapping("/{flagKey}/metrics")
    override fun metrics(@PathVariable flagKey: String): FeatureFlagMetricsResponse {
        val flag = adminService.get(flagKey)
        val windowMetrics = metricsReader.readWindow(
            flagKey = flag.flagKey,
            windowSeconds = flag.windowSeconds,
            metricsResetAt = flag.metricsResetAt,
        )
        return FeatureFlagMetricsResponse.from(windowMetrics)
    }
}
