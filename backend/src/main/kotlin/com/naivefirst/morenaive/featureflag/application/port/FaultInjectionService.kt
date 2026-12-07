package com.naivefirst.morenaive.featureflag.application.port

import com.naivefirst.morenaive.featureflag.domain.FaultConfig

interface FaultInjectionService {
    fun getFaultConfig(flagKey: String): FaultConfig
    fun updateFaultConfig(flagKey: String, config: FaultConfig): FaultConfig
    fun deleteFaultConfig(flagKey: String)
    fun applyFaultIfConfigured(flagKey: String)
}
