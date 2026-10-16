# ADR-0006. 영속성: Exposed DSL(R2DBC) — lab-server 패턴 승계

- 상태: Accepted · 2026-10-16 (개정: Flyway 제거, 수동 SQL 마이그레이션)

## 맥락
ORM은 Exposed로 정했다. `lab-server`에서 Exposed 1.5.x DSL + R2DBC를 이미 운영하고 있고, 함정과 해결책이 정리되어 있다. 이를 그대로 가져온다.

## 결정
| 항목 | 규칙 |
|---|---|
| 버전 | Exposed **1.5.x**: `exposed-core`, `exposed-r2dbc`, `exposed-json`(JSONB), `exposed-java-time` |
| 스타일 | **DSL만** 쓴다. DAO(`Entity`, `IdTable`)는 R2DBC에서 쓸 수 없다. 표마다 `object <Agg>Table : Table("표")` + `toModel(row)` / `assign(stmt, model)` |
| 트랜잭션 | `TransactionPort.write { }` / `read { }`를 **application 핸들러가** 연다. 어댑터는 트랜잭션을 열지 않는다. **`@Transactional`은 쓰지 않는다** (Spring 트랜잭션 매니저와 연결되지 않아 아무 효과가 없다) |
| 재시도 | Exposed 기본 재시도(3회)를 **1회로 고정**한다. 블록 안의 도메인 로직이 다시 실행되면 안 된다 |
| 기동 | 기동 시 DB 메타데이터를 미리 읽는다(`ExposedDatabases.connect()` 패턴). 이벤트 루프에서 `runBlocking`이 일어나지 않게 하려는 것이다. DB가 없으면 부팅에 실패한다 |
| 마이그레이션 | 서비스는 스키마를 올리지 않는다. `infra/db/<service>/V*.sql`을 사람이 순서대로 적용한다. 서비스에는 JDBC 드라이버가 없다 (`r2dbc-postgresql`만 쓴다) |
| 코루틴 버전 | 루트 빌드에서 `extra["kotlin-coroutines.version"]`을 Exposed가 요구하는 값으로 덮어쓴다. 어긋나면 첫 쿼리에서 `NoSuchMethodError`가 난다 |
| 테스트 | `embedded-postgres`(zonky)에 `infra/db/<service>/` SQL을 적용하고 표마다 왕복 테스트(`<Agg>TableTest`)를 쓴다. Docker가 필요 없다 |
| 제약 위반 | 메시지를 파싱하지 않고 `PostgresqlException.errorDetails.constraintName`으로 판별한다 |

## 기각한 대안
- Flyway: 런타임에 JDBC 드라이버가 추가로 들어간다. 운영 중인 lab 방식과 맞추는 쪽을 택했다.
- `exposed-spring-boot4-starter` + `@Transactional`: JDBC 트랜잭션 매니저라서 R2DBC 경로에서는 의미가 없다.

## 결과
- 공통 기반(`TransactionPort`, `ExposedDatabases`, 제약 위반 판별)은 `libs/shared`에 두되, **lab 코드를 복사하지 않고** FDS에서 다시 작성한다 (사용자가 작성).
