package com.gijun.fds.shared.infrastructure.persistence

import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue

fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })

inline fun <reified T : Any> Table.jsonbOf(
    name: String,
    mapper: ObjectMapper,
): Column<T> = jsonb(name, serialize = { mapper.writeValueAsString(it) }, deserialize = { mapper.readValue<T>(it) })
