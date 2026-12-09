package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.dto.FaultConfigDto
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Tag(name = "Feature Flag Demo", description = "v2 장애 주입 제어 API")
interface FaultInjectionControllerDocs {
    @Operation(summary = "현재 v2 장애 주입 설정 조회")
    fun getFault(): FaultConfigDto

    @Operation(summary = "v2 장애 주입 설정 수정")
    fun updateFault(request: FaultConfigDto): FaultConfigDto
}
