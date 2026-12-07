package com.naivefirst.morenaive.demo

import com.naivefirst.morenaive.demo.web.DemoController
import com.naivefirst.morenaive.demo.web.DemoErrorResponse
import com.naivefirst.morenaive.demo.web.DemoResponse
import com.naivefirst.morenaive.featureflag.FeatureFlagKey
import com.naivefirst.morenaive.featureflag.FeatureFlagService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions

class DemoControllerTest {
    private val featureFlagService: FeatureFlagService = mock(FeatureFlagService::class.java)
    private val faultInjector: FaultInjector = mock(FaultInjector::class.java)
    private val v2ResultRecorder: V2ResultRecorder = mock(V2ResultRecorder::class.java)
    private val controller = DemoController(featureFlagService, faultInjector, v2ResultRecorder)

    @Test
    @DisplayName("플래그 판정이 false이면 200과 v1을 반환하고 v2 결과를 기록하지 않는다")
    fun `플래그 판정이 false이면 200과 v1을 반환하고 v2 결과를 기록하지 않는다`() {
        // Given
        given(featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)).willReturn(false)
        // When
        val response = controller.demo()
        // Then
        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(response.body).isEqualTo(DemoResponse("v1"))
        verifyNoInteractions(v2ResultRecorder)
    }

    @Test
    @DisplayName("플래그 판정이 true이고 장애가 없으면 200과 v2를 반환하고 성공을 기록한다")
    fun `플래그 판정이 true이고 장애가 없으면 200과 v2를 반환하고 성공을 기록한다`() {
        // Given
        given(featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)).willReturn(true)
        // When
        val response = controller.demo()
        // Then
        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(response.body).isEqualTo(DemoResponse("v2"))
        verify(faultInjector).apply()
        verify(v2ResultRecorder).success(FeatureFlagKey.DEMO_V2_ROLLOUT)
        verify(v2ResultRecorder, never()).failure(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }

    @Test
    @DisplayName("플래그 판정이 true이고 장애가 주입되면 503과 v2 오류를 반환하고 실패를 기록한다")
    fun `플래그 판정이 true이고 장애가 주입되면 503과 v2 오류를 반환하고 실패를 기록한다`() {
        // Given
        given(featureFlagService.isEnabled(FeatureFlagKey.DEMO_V2_ROLLOUT)).willReturn(true)
        doThrow(V2FailureException()).`when`(faultInjector).apply()
        // When
        val response = controller.demo()
        // Then
        assertThat(response.statusCode.value()).isEqualTo(503)
        assertThat(response.body).isInstanceOfSatisfying(DemoErrorResponse::class.java) {
            assertThat(it.version).isEqualTo("v2")
            assertThat(it.message).isNotBlank()
        }
        verify(v2ResultRecorder).failure(FeatureFlagKey.DEMO_V2_ROLLOUT)
        verify(v2ResultRecorder, never()).success(FeatureFlagKey.DEMO_V2_ROLLOUT)
    }
}
