package com.gijun.fds.fakepg.infrastructure.persistence

import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.published
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerTable
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll

// 트랜잭션 헬퍼가 ADR-0006 규칙(재시도 1회, 기동 시 연결 확인)을 지키는지 진짜 PostgreSQL 로 확인한다.
class FakePgDatabaseTest :
    FunSpec({
        suspend fun FakePgDatabase.ledgerCount(): Long = read { PaymentLedgerTable.selectAll().count() }

        test("write 가 커밋한 기록을 read 가 읽는다") {
            FakePgTestDatabase.connect().use { db ->
                db.write { PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) } }

                db.ledgerCount() shouldBe 1L
            }
        }

        test("write 블록이 예외로 끝나면 블록은 한 번만 실행되고 롤백된다") {
            FakePgTestDatabase.connect().use { db ->
                val attempts = AtomicInteger()

                shouldThrow<IllegalStateException> {
                    db.write {
                        attempts.incrementAndGet()
                        PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) }
                        error("판정 실패")
                    }
                }

                attempts.get() shouldBe 1
                db.ledgerCount() shouldBe 0L
            }
        }

        test("제약 위반으로 끝난 write 도 재시도하지 않는다") {
            FakePgTestDatabase.connect().use { db ->
                db.write { PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) } }
                val attempts = AtomicInteger()

                shouldThrowAny {
                    db.write {
                        attempts.incrementAndGet()
                        PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) }
                    }
                }

                attempts.get() shouldBe 1
            }
        }

        test("중첩된 write 는 바깥 트랜잭션에 합류해서 바깥이 실패하면 함께 롤백된다") {
            FakePgTestDatabase.connect().use { db ->
                shouldThrow<IllegalStateException> {
                    db.write {
                        db.write { PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) } }
                        PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, published) }
                        error("바깥 실패")
                    }
                }

                db.ledgerCount() shouldBe 0L
            }
        }

        test("접속할 수 없는 DB 면 connect 가 기동 시점에 실패한다") {
            val closedPort = ServerSocket(0).use { it.localPort }
            val settings = FakePgTestDatabase.newSettings().copy(url = "r2dbc:postgresql://localhost:$closedPort/fds_fakepg")

            shouldThrowAny { FakePgDatabase.connect(settings) }
        }

        test("Settings 는 r2dbc:postgresql 이 아닌 url 을 거부한다") {
            shouldThrow<IllegalArgumentException> {
                FakePgDatabase.Settings(url = "jdbc:postgresql://localhost/fds_fakepg", username = "u", password = "p", poolSize = 1)
            }
        }

        test("Settings 는 1 보다 작은 pool-size 를 거부한다") {
            shouldThrow<IllegalArgumentException> {
                FakePgDatabase.Settings(url = "r2dbc:postgresql://localhost/fds_fakepg", username = "u", password = "p", poolSize = 0)
            }
        }

        test("Settings 를 로그에 찍어도 비밀번호가 나오지 않는다") {
            val settings =
                FakePgDatabase.Settings(
                    url = "r2dbc:postgresql://localhost/fds_fakepg",
                    username = "fds_app",
                    password = "s3cret-value",
                    poolSize = 1,
                )

            settings.toString() shouldNotContain "s3cret-value"
        }
    })
