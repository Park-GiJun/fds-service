package com.gijun.fds.fakepg

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@ConfigurationPropertiesScan
@SpringBootApplication
class FakePgApplication

fun main(args: Array<String>) {
    runApplication<FakePgApplication>(*args)
}
