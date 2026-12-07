package com.naivefirst.morenaive.featureflag.web

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.internal.FeatureFlagNotFoundException
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsReader
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/feature-flags")
class FeatureFlagController(
    private val featureFlagService: FeatureFlagService,
    private val featureFlagMetricsReader: FeatureFlagMetricsReader,
) : FeatureFlagControllerDocs {
    @PutMapping("/{flagKey}")
    override fun upsert(
        @PathVariable flagKey: String,
        @RequestBody request: UpsertFeatureFlagRequest,
    ): FeatureFlagResponse {
        val featureFlag = featureFlagService.upsert(getFlagKey(flagKey), request.rolloutPercentage)
        return FeatureFlagResponse.from(featureFlag)
    }

    @GetMapping
    override fun list(): List<FeatureFlagResponse> {
        return featureFlagService.list().map(FeatureFlagResponse::from)
    }

    @GetMapping("/{flagKey}")
    override fun get(@PathVariable flagKey: String): FeatureFlagResponse {
        val featureFlag = featureFlagService.get(getFlagKey(flagKey))
        return FeatureFlagResponse.from(featureFlag)
    }

    @DeleteMapping("/{flagKey}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun delete(@PathVariable flagKey: String) {
        featureFlagService.delete(getFlagKey(flagKey))
    }

    @GetMapping("/{flagKey}/metrics")
    override fun metrics(@PathVariable flagKey: String): FeatureFlagMetricsResponse {
        val featureFlag = featureFlagService.get(getFlagKey(flagKey))
        val metrics = featureFlagMetricsReader.read(featureFlag.flagKey, featureFlag.updatedAt)
        return FeatureFlagMetricsResponse.from(metrics)
    }

    private fun getFlagKey(flagKey: String): FeatureFlagKey {
        return FeatureFlagKey.findByKey(flagKey) ?: throw FeatureFlagNotFoundException()
    }
}
