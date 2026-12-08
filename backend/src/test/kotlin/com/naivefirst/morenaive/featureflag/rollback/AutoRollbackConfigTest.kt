package com.naivefirst.morenaive.featureflag.rollback

import com.naivefirst.morenaive.featureflag.metrics.FeatureFlagMetricsProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest

@SpringBootTest
class AutoRollbackConfigTest @Autowired constructor(
    private val featureFlagMetricsProperties: FeatureFlagMetricsProperties,
    private val autoRollbackProperties: AutoRollbackProperties,
) {
    @Test
    @DisplayName("application.yaml 설정으로 집계 창 10초·최소 샘플 20건·에러율 임계치 0.20을 읽는다")
    fun `application_yaml 설정으로 집계 창 10초·최소 샘플 20건·에러율 임계치 0점20을 읽는다`() {
        // Given / When / Then
        assertThat(featureFlagMetricsProperties.windowSeconds).isEqualTo(10)
        assertThat(autoRollbackProperties.minSampleSize).isEqualTo(20L)
        assertThat(autoRollbackProperties.errorRateThreshold).isEqualTo(0.2)
    }
}
