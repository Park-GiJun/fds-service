package com.gijun.fds.trafficbot

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@ConfigurationPropertiesScan
@SpringBootApplication
class TrafficBotApplication

fun main(args: Array<String>) {
    runApplication<TrafficBotApplication>(*args)
}
