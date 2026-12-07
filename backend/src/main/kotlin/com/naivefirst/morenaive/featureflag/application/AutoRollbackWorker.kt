package com.naivefirst.morenaive.featureflag.application

import com.naivefirst.morenaive.featureflag.application.port.FeatureFlagRollbackExecutor
import com.naivefirst.morenaive.featureflag.config.FeatureFlagProperties
import com.naivefirst.morenaive.featureflag.domain.AutoRollbackEvaluator
import com.naivefirst.morenaive.featureflag.infrastructure.out.FeatureFlagRepository
import com.naivefirst.morenaive.featureflag.infrastructure.out.RedisRollbackLock
import com.naivefirst.morenaive.featureflag.infrastructure.out.RedisWindowMetricsReader
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class AutoRollbackWorker(
    private val repository: FeatureFlagRepository,
    private val metricsReader: RedisWindowMetricsReader,
    private val evaluator: AutoRollbackEvaluator,
    private val rollbackLock: RedisRollbackLock,
    private val rollbackExecutor: FeatureFlagRollbackExecutor,
    private val properties: FeatureFlagProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${feature-flag.rollback.poll-interval-ms:1000}")
    fun checkAndRollback() {
        if (!properties.rollback.workerEnabled) {
            return
        }

        val activeFlags = try {
            repository.findByAutoRollbackEnabledTrueAndRolloutPercentageGreaterThan(0)
        } catch (ex: Exception) {
            log.warn("Failed to load active flags for auto-rollback check: {}", ex.message)
            return
        }

        for (entity in activeFlags) {
            val snapshot = entity.toSnapshot()
            val metrics = metricsReader.readWindow(
                flagKey = snapshot.flagKey,
                windowSeconds = snapshot.windowSeconds,
                metricsResetAt = snapshot.metricsResetAt,
            )
            val decision = evaluator.evaluate(snapshot, metrics)
            if (!decision.shouldRollback) {
                continue
            }

            val lockToken = rollbackLock.tryAcquire(snapshot.flagKey) ?: continue
            try {
                rollbackExecutor.executeAutoRollback(
                    flagKey = snapshot.flagKey,
                    expectedVersion = snapshot.version,
                    reason = decision.reason ?: "v2 error rate threshold exceeded",
                )
            } catch (ex: Exception) {
                log.error("Error executing auto-rollback for flag={}: {}", snapshot.flagKey, ex.message)
            } finally {
                rollbackLock.release(snapshot.flagKey, lockToken)
            }
        }
    }
}
