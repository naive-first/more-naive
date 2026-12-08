package com.naivefirst.morenaive.featureflag.internal

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant

@Entity
@Table(name = "feature_flags")
open class FeatureFlag(
    flagKey: String,
    rolloutPercentage: Int,
    createdAt: Instant,
    updatedAt: Instant,
    version: Long? = null,
) {
    @Id
    @Column(name = "flag_key")
    var flagKey: String = flagKey
        protected set

    var rolloutPercentage: Int = rolloutPercentage
        protected set

    var createdAt: Instant = createdAt
        protected set

    var updatedAt: Instant = updatedAt
        protected set

    @Version
    var version: Long? = version
        protected set
}
