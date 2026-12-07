package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.dto.DemoResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Tag(name = "Feature Flag Demo", description = "v1/v2 비율 라우팅 대상 데모 API")
interface DemoControllerDocs {
    @Operation(
        summary = "v1/v2 분기 데모 요청",
        description = "서버 내부 플래그 설정에 따라 v1 또는 v2로 라우팅합니다. v2 장애 시 폴백 없이 503을 반환합니다.",
    )
    fun demo(): DemoResponse
}
