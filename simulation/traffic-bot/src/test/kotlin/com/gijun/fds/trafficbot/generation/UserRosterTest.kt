package com.gijun.fds.trafficbot.generation

import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.persona.Persona
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Duration

class UserRosterTest :
    FunSpec({
        test("페르소나 비율대로 정확한 인원을 배정한다") {
            val spec = TrafficBotFixtures.spec(userCount = 1_000)
            val roster = UserRoster.create(spec, SeedStreams.plan(spec.seed))

            Persona.entries.associateWith { roster.indicesOf(it).size } shouldBe
                mapOf(Persona.STUDENT to 300, Persona.OFFICE_WORKER to 400, Persona.HIGH_SPENDER to 150, Persona.SUBSCRIBER to 150)
        }

        test("비율이 나누어떨어지지 않아도 인원 합은 사용자 수와 같다") {
            UserRoster.headCounts(TrafficBotFixtures.MIX, 7).values.sum() shouldBe 7
            UserRoster.headCounts(TrafficBotFixtures.MIX, 1).values.sum() shouldBe 1
        }

        test("5% 는 따라잡기 구간 중간에 신규 가입으로 등장하고 나머지는 처음부터 있다") {
            val spec = TrafficBotFixtures.spec(userCount = 1_000, catchUpDays = 90)
            val roster = UserRoster.create(spec, SeedStreams.plan(spec.seed))
            val start = spec.catchUpStartAt.toEpochMilli()
            val span = Duration.ofDays(90).toMillis()

            val newUsers = (0 until roster.size).filter(roster::isNewUser)
            newUsers.size shouldBe 50
            newUsers.all { roster.joinedAtMillisOf(it) in (start + span / 4)..(start + span * 3 / 4) } shouldBe true
            (0 until roster.size).filterNot(roster::isNewUser).all { roster.joinedAtMillisOf(it) == start } shouldBe true
        }

        test("userId 는 u_ 뒤에 6자리 숫자다") {
            UserRoster.userIdOf(0).value shouldBe "u_000001"
            UserRoster.userIdOf(122).value shouldBe "u_000123"
        }
    })
