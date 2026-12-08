package com.naivefirst.morenaive.featureflag.web

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Tag(name = "피처 플래그")
interface FeatureFlagControllerDocs {
    @Operation(summary = "피처 플래그 설정 (없으면 생성)")
    fun upsert(flagKey: String, request: UpsertFeatureFlagRequest): FeatureFlagResponse

    @Operation(summary = "피처 플래그 목록 조회")
    fun list(): List<FeatureFlagResponse>

    @Operation(summary = "피처 플래그 상세 조회")
    fun get(flagKey: String): FeatureFlagResponse

    @Operation(summary = "피처 플래그 삭제")
    fun delete(flagKey: String)

    @Operation(summary = "피처 플래그 v2 최근 윈도우 성공·실패·에러율 조회")
    fun metrics(flagKey: String): FeatureFlagMetricsResponse
}
