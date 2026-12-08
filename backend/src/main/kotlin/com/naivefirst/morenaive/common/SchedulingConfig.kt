package com.naivefirst.morenaive.common

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling

@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "feature-flag.scheduling", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class SchedulingConfig
