package com.naivefirst.morenaive.featureflag.infrastructure.out

import com.naivefirst.morenaive.featureflag.domain.FeatureFlagSnapshot

enum class ConfigEventAction {
    UPSERT,
    DELETE,
}

data class FeatureFlagConfigEvent(
    val flagKey: String,
    val version: Long,
    val action: ConfigEventAction,
    val snapshot: FeatureFlagSnapshot? = null,
)
