package com.gijun.fds.trafficbot.generation

import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.run.RunSpec
import java.time.Duration
import kotlin.random.Random

/**
 * 실행의 가상 사용자 명단: 페르소나와 등장 시각 (SIM001 §3.1). seed 로 만든 계획 난수열에서 정한다.
 *
 * - 페르소나 비율은 표본 비율이 아니라 **정확한 인원**이다 (최대 나머지 방식). 시나리오 대상 인원이 실행마다 흔들리지 않게 한다.
 * - [isNewUser]인 사용자는 따라잡기 구간 중간(25% ~ 75% 지점)에 "신규 가입"으로 등장한다. 나머지는 처음부터 있다.
 */
class UserRoster private constructor(
    private val personas: Array<Persona>,
    private val joinedAtMillis: LongArray,
    private val newUsers: BooleanArray,
) {
    val size: Int get() = personas.size

    fun personaOf(userIndex: Int): Persona = personas[userIndex]

    fun joinedAtMillisOf(userIndex: Int): Long = joinedAtMillis[userIndex]

    fun isNewUser(userIndex: Int): Boolean = newUsers[userIndex]

    fun indicesOf(persona: Persona): List<Int> = personas.indices.filter { personas[it] == persona }

    companion object {
        private const val PERCENT = 100
        private const val JOIN_FROM_FRACTION = 0.25
        private const val JOIN_UNTIL_FRACTION = 0.75

        /** naming §10: `u_<6자리>`. 번호는 1부터 센다. */
        fun userIdOf(userIndex: Int): UserId = UserId("u_%06d".format(userIndex + 1))

        fun create(
            spec: RunSpec,
            random: Random,
        ): UserRoster {
            val count = spec.userCount
            val personas = arrayOfNulls<Persona>(count)
            val order = random.shuffled(IntArray(count) { it })
            var cursor = 0
            for ((persona, headCount) in headCounts(spec.personaMix, count)) {
                repeat(headCount) { personas[order[cursor++]] = persona }
            }

            val startMillis = spec.catchUpStartAt.toEpochMilli()
            val spanMillis = Duration.ofDays(spec.catchUpDays.toLong()).toMillis()
            val joinedAt = LongArray(count) { startMillis }
            val newUsers = BooleanArray(count)
            val newUserCount = count * spec.newUserPercent / PERCENT
            random.shuffled(IntArray(count) { it }).take(newUserCount).forEach { userIndex ->
                newUsers[userIndex] = true
                val fraction = random.nextUniform(JOIN_FROM_FRACTION, JOIN_UNTIL_FRACTION)
                joinedAt[userIndex] = startMillis + (spanMillis * fraction).toLong()
            }
            return UserRoster(
                personas = Array(count) { requireNotNull(personas[it]) { "페르소나가 배정되지 않은 사용자가 있다: $it" } },
                joinedAtMillis = joinedAt,
                newUsers = newUsers,
            )
        }

        /** 비율을 정확한 인원으로 바꾼다. 내림한 뒤 남는 인원은 나머지가 큰 페르소나부터 1명씩 준다. */
        fun headCounts(
            mix: Map<Persona, Int>,
            userCount: Int,
        ): Map<Persona, Int> {
            val floors = Persona.entries.associateWith { mix.getValue(it) * userCount / PERCENT }
            val remaining = userCount - floors.values.sum()
            val bonus =
                Persona.entries
                    .sortedWith(compareByDescending<Persona> { mix.getValue(it) * userCount % PERCENT }.thenBy { it.ordinal })
                    .take(remaining)
                    .toSet()
            return Persona.entries.associateWith { floors.getValue(it) + if (it in bonus) 1 else 0 }
        }
    }
}
