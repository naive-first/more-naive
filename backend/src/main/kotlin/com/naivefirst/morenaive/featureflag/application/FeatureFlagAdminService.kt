package com.naivefirst.morenaive.featureflag.application

import com.naivefirst.morenaive.featureflag.application.port.FaultInjectionService
import com.naivefirst.morenaive.featureflag.application.port.FeatureFlagMetricsRecorder
import com.naivefirst.morenaive.featureflag.application.port.FeatureFlagRollbackExecutor
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagAlreadyExistsException
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagEntity
import com.naivefirst.morenaive.featureflag.domain.FeatureFlagNotFoundException
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import com.naivefirst.morenaive.featureflag.domain.InvalidFeatureFlagRequestException
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagCacheService
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

data class CreateFeatureFlagCommand(
    val flagKey: String,
    val description: String = "",
    val rolloutPercentage: Int,
    val autoRollbackEnabled: Boolean = true,
    val errorRateThreshold: Double = 0.20,
    val minSampleSize: Int = 20,
    val windowSeconds: Int = 10,
)

data class UpdateFeatureFlagCommand(
    val description: String? = null,
    val rolloutPercentage: Int? = null,
    val autoRollbackEnabled: Boolean? = null,
    val errorRateThreshold: Double? = null,
    val minSampleSize: Int? = null,
    val windowSeconds: Int? = null,
)

@Service
class FeatureFlagAdminService(
    private val repository: FeatureFlagRepository,
    private val cacheService: FeatureFlagCacheService,
    private val faultInjectionService: FaultInjectionService,
    private val metricsRecorder: FeatureFlagMetricsRecorder,
    private val clock: Clock,
) : FeatureFlagRollbackExecutor {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    fun create(command: CreateFeatureFlagCommand): FeatureFlagEntity {
        val key = command.flagKey.trim()
        validateFlagKey(key)
        validateRolloutPercentage(command.rolloutPercentage)
        validatePolicy(command.errorRateThreshold, command.minSampleSize, command.windowSeconds)

        if (repository.existsById(key)) {
            throw FeatureFlagAlreadyExistsException(key)
        }

        val now = clock.instant()
        val entity = FeatureFlagEntity(
            flagKey = key,
            description = command.description,
            rolloutPercentage = command.rolloutPercentage,
            status = FlagStatus.ACTIVE,
            autoRollbackEnabled = command.autoRollbackEnabled,
            errorRateThreshold = command.errorRateThreshold,
            minSampleSize = command.minSampleSize,
            windowSeconds = command.windowSeconds,
            metricsResetAt = now,
            version = 1L,
            createdAt = now,
            updatedAt = now,
        )
        val saved = repository.saveAndFlush(entity)
        cacheService.updateAndBroadcast(saved.toSnapshot())
        return saved
    }

    @Transactional(readOnly = true)
    fun list(): List<FeatureFlagEntity> = repository.findAllByOrderByFlagKeyAsc()

    @Transactional(readOnly = true)
    fun get(flagKey: String): FeatureFlagEntity =
        repository.findById(flagKey).orElseThrow { FeatureFlagNotFoundException(flagKey) }

    @Transactional
    fun update(flagKey: String, command: UpdateFeatureFlagCommand): FeatureFlagEntity {
        val entity = repository.findById(flagKey).orElseThrow { FeatureFlagNotFoundException(flagKey) }

        val newRollout = command.rolloutPercentage ?: entity.rolloutPercentage
        val newThreshold = command.errorRateThreshold ?: entity.errorRateThreshold
        val newMinSample = command.minSampleSize ?: entity.minSampleSize
        val newWindowSeconds = command.windowSeconds ?: entity.windowSeconds

        validateRolloutPercentage(newRollout)
        validatePolicy(newThreshold, newMinSample, newWindowSeconds)

        val now = clock.instant()
        val shouldResetMetrics = (entity.status == FlagStatus.AUTO_ROLLBACK || entity.rolloutPercentage == 0) && newRollout > 0

        command.description?.let { entity.description = it }
        entity.rolloutPercentage = newRollout
        command.autoRollbackEnabled?.let { entity.autoRollbackEnabled = it }
        entity.errorRateThreshold = newThreshold
        entity.minSampleSize = newMinSample
        entity.windowSeconds = newWindowSeconds

        if (shouldResetMetrics) {
            entity.status = FlagStatus.ACTIVE
            entity.metricsResetAt = now
            metricsRecorder.clearRecentBuckets(flagKey, newWindowSeconds)
        }

        entity.version += 1L
        entity.updatedAt = now

        val saved = repository.saveAndFlush(entity)
        cacheService.updateAndBroadcast(saved.toSnapshot())
        return saved
    }

    @Transactional
    fun delete(flagKey: String) {
        val entity = repository.findById(flagKey).orElseThrow { FeatureFlagNotFoundException(flagKey) }
        val nextVersion = entity.version + 1L
        repository.delete(entity)
        repository.flush()
        cacheService.deleteAndBroadcast(flagKey, nextVersion)
        faultInjectionService.deleteFaultConfig(flagKey)
    }

    @Transactional
    override fun executeAutoRollback(flagKey: String, expectedVersion: Long, reason: String): Boolean {
        val now = clock.instant()
        val updatedRows = repository.compareAndSwapAutoRollback(
            flagKey = flagKey,
            expectedVersion = expectedVersion,
            status = FlagStatus.AUTO_ROLLBACK,
            reason = reason,
            now = now,
        )
        if (updatedRows == 0) {
            return false
        }
        val reloaded = repository.findById(flagKey).orElse(null) ?: return false
        cacheService.updateAndBroadcast(reloaded.toSnapshot())
        log.warn("Auto-rolled back flag={} to 0% (version={}, reason={})", flagKey, reloaded.version, reason)
        return true
    }

    private fun validateFlagKey(flagKey: String) {
        if (flagKey.isBlank() || flagKey.length > 100) {
            throw InvalidFeatureFlagRequestException("flagKey must be 1..100 characters")
        }
    }

    private fun validateRolloutPercentage(rolloutPercentage: Int) {
        if (rolloutPercentage !in 0..100) {
            throw InvalidFeatureFlagRequestException("rolloutPercentage must be between 0 and 100")
        }
    }

    private fun validatePolicy(threshold: Double, minSampleSize: Int, windowSeconds: Int) {
        if (threshold <= 0.0 || threshold > 1.0) {
            throw InvalidFeatureFlagRequestException("errorRateThreshold must be in (0.0, 1.0]")
        }
        if (minSampleSize < 1) {
            throw InvalidFeatureFlagRequestException("minSampleSize must be >= 1")
        }
        if (windowSeconds !in 5..300) {
            throw InvalidFeatureFlagRequestException("windowSeconds must be between 5 and 300")
        }
    }
}
