package com.naivefirst.morenaive.demo.web

data class FaultSettingsRequest(
    val failureRate: Double,
    val latencyMs: Long,
)
