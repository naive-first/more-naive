package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagEntity
import com.naivefirst.morenaive.featureflag.domain.FlagStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.Instant

interface FeatureFlagRepository : JpaRepository<FeatureFlagEntity, String> {
    fun findAllByOrderByFlagKeyAsc(): List<FeatureFlagEntity>

    fun findByAutoRollbackEnabledTrueAndRolloutPercentageGreaterThan(rolloutPercentage: Int): List<FeatureFlagEntity>

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        UPDATE FeatureFlagEntity f
        SET f.rolloutPercentage = 0,
            f.status = :status,
            f.lastRollbackReason = :reason,
            f.lastRollbackAt = :now,
            f.version = f.version + 1,
            f.updatedAt = :now
        WHERE f.flagKey = :flagKey
          AND f.version = :expectedVersion
          AND f.rolloutPercentage > 0
        """,
    )
    fun compareAndSwapAutoRollback(
        @Param("flagKey") flagKey: String,
        @Param("expectedVersion") expectedVersion: Long,
        @Param("status") status: FlagStatus,
        @Param("reason") reason: String,
        @Param("now") now: Instant,
    ): Int
}
