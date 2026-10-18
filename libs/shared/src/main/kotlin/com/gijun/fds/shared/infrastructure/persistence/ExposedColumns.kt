package com.gijun.fds.shared.infrastructure.persistence

import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.readValue

/** `TIMESTAMPTZ` ↔ `Instant`. 시각은 UTC `Instant`로 다룬다 (CLAUDE.md 도메인 값 규칙). */
fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })

/** `JSONB` ↔ 값. 목록·구조는 배열 타입 대신 JSONB 로 둔다 (naming §4). 매퍼는 서비스의 JSON 매퍼를 넘긴다. */
inline fun <reified T : Any> Table.jsonbOf(
    name: String,
    mapper: ObjectMapper,
): Column<T> = jsonb(name, serialize = { mapper.writeValueAsString(it) }, deserialize = { mapper.readValue<T>(it) })
