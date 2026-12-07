package com.naivefirst.morenaive.common

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import kotlin.random.Random

@Configuration
class CommonConfig {
    @Bean
    fun clock(): Clock {
        return Clock.systemUTC()
    }

    @Bean
    fun random(): Random {
        return Random.Default
    }
}
