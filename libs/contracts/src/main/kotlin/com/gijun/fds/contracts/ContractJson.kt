package com.gijun.fds.contracts

import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import tools.jackson.module.kotlin.jacksonTypeRef

object ContractJson {
    val mapper: JsonMapper =
        JsonMapper
            .builder()
            .addModule(KotlinModule.Builder().build())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build()

    fun write(value: Any): String = mapper.writeValueAsString(value)

    inline fun <reified T> readEnvelope(json: String): EventEnvelope<T> = mapper.readValue(json, jacksonTypeRef<EventEnvelope<T>>())
}
