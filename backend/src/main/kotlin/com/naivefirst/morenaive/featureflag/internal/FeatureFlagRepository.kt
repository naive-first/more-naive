package com.naivefirst.morenaive.featureflag.internal

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

interface FeatureFlagRepository : JpaRepository<FeatureFlag, String> {
    @Transactional
    @Modifying
    @Query(
        "UPDATE FeatureFlag f SET f.rolloutPercentage = :rolloutPercentage, f.updatedAt = :now, f.version = f.version + 1 " +
            "WHERE f.flagKey = :flagKey AND f.version = :version",
    )
    fun updateRollout(flagKey: String, version: Long, rolloutPercentage: Int, now: Instant): Int

    @Transactional
    @Modifying
    @Query(
        "UPDATE FeatureFlag f SET f.rolloutPercentage = 0, f.updatedAt = :now, f.version = f.version + 1 " +
            "WHERE f.flagKey = :flagKey AND f.version = :version AND f.rolloutPercentage > 0",
    )
    fun rollbackToZero(flagKey: String, version: Long, now: Instant): Int
}
