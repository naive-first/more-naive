package com.naivefirst.morenaive.featureflag.demo

interface FaultInjectionService {
    fun getFaultConfig(flagKey: String): FaultConfig
    fun updateFaultConfig(flagKey: String, config: FaultConfig): FaultConfig
    fun deleteFaultConfig(flagKey: String)
    fun applyFaultIfConfigured(flagKey: String)
}
