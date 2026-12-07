package com.naivefirst.morenaive.demo.web

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity

@Tag(name = "데모")
interface DemoControllerDocs {
    @Operation(summary = "플래그 비율에 따라 v1 또는 v2로 처리 (v2 실패 시 503)")
    fun demo(): ResponseEntity<Any>

    @Operation(summary = "v2 장애 주입 설정 조회")
    fun getFault(): FaultSettingsResponse

    @Operation(summary = "v2 장애 주입 설정 (실패율 0.0~1.0, 지연 ms)")
    fun updateFault(request: FaultSettingsRequest): FaultSettingsResponse
}
