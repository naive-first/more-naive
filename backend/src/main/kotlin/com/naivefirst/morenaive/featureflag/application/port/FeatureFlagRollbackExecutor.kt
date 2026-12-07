package com.naivefirst.morenaive.featureflag.application.port

interface FeatureFlagRollbackExecutor {
    fun executeAutoRollback(flagKey: String, expectedVersion: Long, reason: String): Boolean
}
