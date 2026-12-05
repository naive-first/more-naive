package com.naivefirst.morenaive.featureflag.demo

class SimulatedV2FailureException(
    message: String = "Simulated v2 backend failure",
) : RuntimeException(message)
