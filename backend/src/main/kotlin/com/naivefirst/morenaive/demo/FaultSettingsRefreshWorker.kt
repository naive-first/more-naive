package com.naivefirst.morenaive.demo

import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

@Component
class FaultSettingsRefreshWorker(
    private val faultInjector: FaultInjector,
) {
    @Scheduled(fixedRate = 1000)
    fun refresh() {
        faultInjector.refresh()
    }
}
