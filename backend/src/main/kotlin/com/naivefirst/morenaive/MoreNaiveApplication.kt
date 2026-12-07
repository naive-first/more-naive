package com.naivefirst.morenaive

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class MoreNaiveApplication

fun main(args: Array<String>) {
    runApplication<MoreNaiveApplication>(*args)
}
