package com.naivefirst.morenaive.featureflag.application

import com.naivefirst.morenaive.featureflag.domain.RouteVersion
import com.naivefirst.morenaive.featureflag.domain.TrafficRouter
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagCacheService
import org.springframework.stereotype.Service

@Service
class FeatureFlagEvaluationService(
    private val cacheService: FeatureFlagCacheService,
    private val trafficRouter: TrafficRouter,
) {
    fun evaluate(flagKey: String): RouteVersion {
        val snapshot = cacheService.getFlag(flagKey) ?: return RouteVersion.V1
        return trafficRouter.decide(snapshot.rolloutPercentage)
    }
}
