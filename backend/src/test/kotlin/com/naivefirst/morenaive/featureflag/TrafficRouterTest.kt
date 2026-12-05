package com.naivefirst.morenaive.featureflag

import com.naivefirst.morenaive.featureflag.domain.RouteVersion
import com.naivefirst.morenaive.featureflag.domain.TrafficRouter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class TrafficRouterTest {
    private val router = TrafficRouter()

    @Test
    @DisplayName("0%는 항상 v1, 100%는 항상 v2를 반환한다")
    fun `boundary percentages always route deterministically`() {
        repeat(50) {
            assertThat(router.decide(0)).isEqualTo(RouteVersion.V1)
            assertThat(router.decide(100)).isEqualTo(RouteVersion.V2)
        }
    }

    @Test
    @DisplayName("1~99%는 난수 값이 rolloutPercentage 미만이면 v2, 이상이면 v1을 반환한다")
    fun `partial rollout routes by random draw threshold`() {
        assertThat(router.decide(30) { 0 }).isEqualTo(RouteVersion.V2)
        assertThat(router.decide(30) { 29 }).isEqualTo(RouteVersion.V2)
        assertThat(router.decide(30) { 30 }).isEqualTo(RouteVersion.V1)
        assertThat(router.decide(30) { 99 }).isEqualTo(RouteVersion.V1)
    }
}
