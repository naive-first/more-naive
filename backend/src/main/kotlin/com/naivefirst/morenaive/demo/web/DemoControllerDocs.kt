package com.naivefirst.morenaive.demo.web

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity

@Tag(name = "데모")
interface DemoControllerDocs {
    @Operation(summary = "플래그 비율에 따라 v1 또는 v2로 처리 (v2 실패 시 503)")
    fun demo(): ResponseEntity<Any>
}
