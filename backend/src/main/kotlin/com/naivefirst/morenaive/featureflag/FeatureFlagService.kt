package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.cache.FeatureFlagLocalCache
import com.naivefirst.morenaive.featureflag.internal.FeatureFlag
import com.naivefirst.morenaive.featureflag.internal.FeatureFlagNotFoundException
import com.naivefirst.morenaive.featureflag.internal.FeatureFlagRepository
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagChanged
import com.naivefirst.morenaive.featureflag.sync.FeatureFlagSync
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.data.domain.Sort
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import java.time.Clock
import kotlin.random.Random

@Service
class FeatureFlagService(
    private val featureFlagRepository: FeatureFlagRepository,
    private val featureFlagLocalCache: FeatureFlagLocalCache,
    private val featureFlagSync: FeatureFlagSync,
    private val clock: Clock,
    private val random: Random,
) {
    fun isEnabled(key: FeatureFlagKey): Boolean {
        val featureFlagState = featureFlagLocalCache.find(key.key) ?: return false
        return random.nextInt(PERCENT_BOUND) < featureFlagState.rolloutPercentage
    }

    fun upsert(key: FeatureFlagKey, rolloutPercentage: Int): FeatureFlag {
        val existingFeatureFlag = featureFlagRepository.findByIdOrNull(key.key)
        if (existingFeatureFlag == null) {
            val now = clock.instant()
            val createdFeatureFlag = featureFlagRepository.save(FeatureFlag(key.key, rolloutPercentage, now, now))
            featureFlagSync.onChanged(toChanged(createdFeatureFlag))
            return createdFeatureFlag
        }
        val updatedFeatureFlag = updateRollout(existingFeatureFlag, rolloutPercentage)
        featureFlagSync.onChanged(toChanged(updatedFeatureFlag))
        return updatedFeatureFlag
    }

    fun list(): List<FeatureFlag> {
        return featureFlagRepository.findAll(Sort.by("flagKey"))
    }

    fun get(key: FeatureFlagKey): FeatureFlag {
        return featureFlagRepository.findByIdOrNull(key.key) ?: throw FeatureFlagNotFoundException()
    }

    fun delete(key: FeatureFlagKey) {
        featureFlagRepository.deleteById(key.key)
        featureFlagSync.onChanged(FeatureFlagChanged.deleted(key.key))
    }

    fun rollback(key: FeatureFlagKey): Boolean {
        val currentFeatureFlag = featureFlagRepository.findByIdOrNull(key.key) ?: return false
        val currentVersion = requireNotNull(currentFeatureFlag.version)
        val isRolledBack = currentFeatureFlag.rolloutPercentage > 0 &&
            featureFlagRepository.rollbackToZero(key.key, currentVersion, clock.instant()) == 1
        if (isRolledBack) {
            featureFlagSync.onChanged(FeatureFlagChanged(key.key, 0, currentVersion + 1))
            return true
        }
        republishCurrent(key)
        return false
    }

    private fun updateRollout(existingFeatureFlag: FeatureFlag, rolloutPercentage: Int): FeatureFlag {
        val flagKey = existingFeatureFlag.flagKey
        val expectedVersion = requireNotNull(existingFeatureFlag.version)
        val updatedRows = featureFlagRepository.updateRollout(flagKey, expectedVersion, rolloutPercentage, clock.instant())
        if (updatedRows == 0) {
            throw OptimisticLockingFailureException("Feature flag $flagKey was changed concurrently")
        }
        return featureFlagRepository.findByIdOrNull(flagKey) ?: throw FeatureFlagNotFoundException()
    }

    private fun republishCurrent(key: FeatureFlagKey) {
        val currentFeatureFlag = featureFlagRepository.findByIdOrNull(key.key) ?: return
        featureFlagSync.onChanged(toChanged(currentFeatureFlag))
    }

    private fun toChanged(featureFlag: FeatureFlag): FeatureFlagChanged {
        return FeatureFlagChanged(featureFlag.flagKey, featureFlag.rolloutPercentage, requireNotNull(featureFlag.version))
    }

    companion object {
        private const val PERCENT_BOUND = 100
    }
}
