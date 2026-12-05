package com.naivefirst.morenaive.featureflag.service

interface FeatureFlagRollbackExecutor {
    fun executeAutoRollback(flagKey: String, expectedVersion: Long, reason: String): Boolean
}
