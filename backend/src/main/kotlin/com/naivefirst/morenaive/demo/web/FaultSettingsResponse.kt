package com.naivefirst.morenaive.demo.web

import com.naivefirst.morenaive.demo.FaultSettings

data class FaultSettingsResponse(
    val failureRate: Double,
    val latencyMs: Long,
) {
    companion object {
        fun from(faultSettings: FaultSettings): FaultSettingsResponse {
            return FaultSettingsResponse(faultSettings.failureRate, faultSettings.latencyMs)
        }
    }
}
