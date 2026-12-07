package com.naivefirst.morenaive.featureflag.internal

import com.naivefirst.morenaive.common.NotFoundException

class FeatureFlagNotFoundException : NotFoundException("Feature flag not found")
