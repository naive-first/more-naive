package com.naivefirst.morenaive.featureflag.service

import com.naivefirst.morenaive.featureflag.cache.FeatureFlagCacheService
import com.naivefirst.morenaive.featureflag.domain.RouteVersion
import com.naivefirst.morenaive.featureflag.domain.TrafficRouter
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
