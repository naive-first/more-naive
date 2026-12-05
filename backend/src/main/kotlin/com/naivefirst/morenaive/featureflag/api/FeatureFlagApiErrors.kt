package com.naivefirst.morenaive.featureflag.api

import com.naivefirst.morenaive.featureflag.demo.DemoController
import com.naivefirst.morenaive.featureflag.demo.SimulatedV2FailureException
import com.naivefirst.morenaive.featureflag.service.FeatureFlagAlreadyExistsException
import com.naivefirst.morenaive.featureflag.service.FeatureFlagNotFoundException
import com.naivefirst.morenaive.featureflag.service.InvalidFeatureFlagRequestException
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestControllerAdvice

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(
    basePackageClasses = [
        FeatureFlagController::class,
        FaultInjectionController::class,
        DemoController::class,
    ],
)
class FeatureFlagApiErrors {
    @ExceptionHandler(InvalidFeatureFlagRequestException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun badRequest(ex: InvalidFeatureFlagRequestException): FeatureFlagErrorResponse =
        FeatureFlagErrorResponse(message = ex.message ?: "Invalid request")

    @ExceptionHandler(FeatureFlagNotFoundException::class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun notFound(ex: FeatureFlagNotFoundException): FeatureFlagErrorResponse =
        FeatureFlagErrorResponse(message = ex.message ?: "Feature flag not found")

    @ExceptionHandler(FeatureFlagAlreadyExistsException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun conflict(ex: FeatureFlagAlreadyExistsException): FeatureFlagErrorResponse =
        FeatureFlagErrorResponse(message = ex.message ?: "Feature flag already exists")

    @ExceptionHandler(SimulatedV2FailureException::class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    fun serviceUnavailable(ex: SimulatedV2FailureException): FeatureFlagErrorResponse =
        FeatureFlagErrorResponse(message = ex.message ?: "Simulated v2 backend failure", version = "v2")
}
