package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import com.naivefirst.morenaive.featureflag.internal.FeatureFlag
import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsReader
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class AutoRollbackWorker(
    private val featureFlagService: FeatureFlagService,
    private val featureFlagMetricsReader: FeatureFlagMetricsReader,
    private val autoRollbackPolicy: AutoRollbackPolicy,
) {
    @Scheduled(fixedRate = 1000)
    fun check() {
        featureFlagService.list()
            .filter { featureFlag -> featureFlag.rolloutPercentage > 0 }
            .forEach { featureFlag -> checkFlag(featureFlag) }
    }

    private fun checkFlag(featureFlag: FeatureFlag) {
        val key = FeatureFlagKey.findByKey(featureFlag.flagKey) ?: return
        try {
            val metrics = featureFlagMetricsReader.read(featureFlag.flagKey, featureFlag.updatedAt)
            if (!autoRollbackPolicy.shouldRollBack(metrics)) {
                return
            }
            val isRolledBack = featureFlagService.rollback(key)
            log.warn(
                "Auto rollback flag={} rolledBack={} samples={} errorRate={}",
                featureFlag.flagKey,
                isRolledBack,
                metrics.sampleCount,
                metrics.errorRate,
            )
        } catch (exception: Exception) {
            log.warn("Auto rollback check failed for flag={}", featureFlag.flagKey, exception)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(AutoRollbackWorker::class.java)
    }
}
