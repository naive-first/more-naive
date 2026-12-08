package com.naivefirst.morenaive.featureflag

enum class FeatureFlagKey(val key: String) {
    DEMO_V2_ROLLOUT("demo-v2-rollout"),
    ;

    companion object {
        fun findByKey(key: String): FeatureFlagKey? {
            return entries.find { flagKey -> flagKey.key == key }
        }
    }
}
