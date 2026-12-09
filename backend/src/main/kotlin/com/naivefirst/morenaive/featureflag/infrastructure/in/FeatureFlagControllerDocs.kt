package com.naivefirst.morenaive.featureflag.infrastructure.`in`

import com.naivefirst.morenaive.featureflag.dto.CreateFeatureFlagRequest
import com.naivefirst.morenaive.featureflag.dto.FeatureFlagMetricsResponse
import com.naivefirst.morenaive.featureflag.dto.FeatureFlagResponse
import com.naivefirst.morenaive.featureflag.dto.UpdateFeatureFlagRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity

@Tag(name = "Feature Flag", description = "피쳐플래그 관리 및 슬라이딩 윈도우 v2 메트릭 조회 API")
interface FeatureFlagControllerDocs {
    @Operation(summary = "피쳐플래그 생성")
    fun create(request: CreateFeatureFlagRequest): ResponseEntity<FeatureFlagResponse>

    @Operation(summary = "피쳐플래그 목록 조회")
    fun list(): List<FeatureFlagResponse>

    @Operation(summary = "피쳐플래그 상세 조회")
    fun get(flagKey: String): FeatureFlagResponse

    @Operation(summary = "피쳐플래그 비율 및 정책 수정")
    fun update(flagKey: String, request: UpdateFeatureFlagRequest): FeatureFlagResponse

    @Operation(summary = "피쳐플래그 삭제")
    fun delete(flagKey: String)

    @Operation(summary = "피쳐플래그 현재 윈도우 v2 메트릭 조회")
    fun metrics(flagKey: String): FeatureFlagMetricsResponse
}
