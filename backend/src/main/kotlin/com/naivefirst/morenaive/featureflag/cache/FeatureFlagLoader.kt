package com.naivefirst.morenaive.featureflag.cache

import com.naivefirst.morenaive.featureflag.internal.FeatureFlagRepository
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component

@Component
class FeatureFlagLoader(
    private val featureFlagRedisCache: FeatureFlagRedisCache,
    private val featureFlagRepository: FeatureFlagRepository,
) {
    fun load(flagKey: String): FeatureFlagState? {
        return findInRedis(flagKey) ?: findInDatabase(flagKey)
    }

    private fun findInRedis(flagKey: String): FeatureFlagState? {
        try {
            return featureFlagRedisCache.find(flagKey)
        } catch (exception: Exception) {
            log.warn("Redis read failed for flag={}, falling back to DB", flagKey, exception)
            return null
        }
    }

    private fun findInDatabase(flagKey: String): FeatureFlagState? {
        val featureFlag = featureFlagRepository.findByIdOrNull(flagKey) ?: return null
        val state = FeatureFlagState(featureFlag.flagKey, featureFlag.rolloutPercentage, requireNotNull(featureFlag.version))
        try {
            featureFlagRedisCache.putIfAbsent(state)
        } catch (exception: Exception) {
            log.warn("Redis fill failed for flag={}", flagKey, exception)
        }
        return state
    }

    companion object {
        private val log = LoggerFactory.getLogger(FeatureFlagLoader::class.java)
    }
}
