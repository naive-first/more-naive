package com.naivefirst.morenaive.featureflag.domain

class FeatureFlagNotFoundException(flagKey: String) : RuntimeException("Feature flag not found: $flagKey")

class FeatureFlagAlreadyExistsException(flagKey: String) : RuntimeException("Feature flag already exists: $flagKey")

class InvalidFeatureFlagRequestException(message: String) : RuntimeException(message)

class SimulatedV2FailureException(
    message: String = "Simulated v2 backend failure",
) : RuntimeException(message)
