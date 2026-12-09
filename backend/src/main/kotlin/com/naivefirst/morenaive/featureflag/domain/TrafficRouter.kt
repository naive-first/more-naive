package com.naivefirst.morenaive.featureflag.domain

import org.springframework.stereotype.Component
import java.util.concurrent.ThreadLocalRandom

enum class RouteVersion(val label: String) {
    V1("v1"),
    V2("v2"),
}

@Component
class TrafficRouter {
    fun decide(
        rolloutPercentage: Int,
        randomIntSupplier: () -> Int = { ThreadLocalRandom.current().nextInt(100) },
    ): RouteVersion {
        if (rolloutPercentage <= 0) {
            return RouteVersion.V1
        }
        if (rolloutPercentage >= 100) {
            return RouteVersion.V2
        }
        val draw = randomIntSupplier()
        return if (draw < rolloutPercentage) RouteVersion.V2 else RouteVersion.V1
    }
}
