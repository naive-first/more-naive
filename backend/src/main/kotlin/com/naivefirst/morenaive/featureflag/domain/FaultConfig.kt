package com.naivefirst.morenaive.featureflag.domain

data class FaultConfig(
    val failureRate: Double = 0.0,
    val latencyMs: Long = 0L,
) {
    companion object {
        val NONE = FaultConfig(failureRate = 0.0, latencyMs = 0L)
    }
}
