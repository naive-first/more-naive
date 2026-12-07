package com.naivefirst.morenaive.demo

import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import org.springframework.stereotype.Component

@Component
class V2ResultRecorder {
    fun success(key: FeatureFlagKey) {}

    fun failure(key: FeatureFlagKey) {}
}
