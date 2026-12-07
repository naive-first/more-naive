package com.naivefirst.morenaive.common

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "오류 응답")
data class ErrorResponse(
    @field:Schema(description = "오류 사유. 내부 예외와 접속 정보는 담지 않습니다.", example = "Invalid request", requiredMode = Schema.RequiredMode.REQUIRED)
    val message: String,
)
