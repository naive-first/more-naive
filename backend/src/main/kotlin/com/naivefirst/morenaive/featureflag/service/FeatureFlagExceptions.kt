package com.naivefirst.morenaive.featureflag.service

class FeatureFlagNotFoundException(flagKey: String) : RuntimeException("Feature flag not found: $flagKey")

class FeatureFlagAlreadyExistsException(flagKey: String) : RuntimeException("Feature flag already exists: $flagKey")

class InvalidFeatureFlagRequestException(message: String) : RuntimeException(message)
