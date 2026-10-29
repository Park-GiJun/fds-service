---
description: FDS 도메인 서비스(Spring WebFlux MSA 모듈)를 컨벤션대로 스캐폴드한다
argument-hint: <name> (예: case — "-service" 접미사·포트·패키지는 자동)
allowed-tools: Read, Write, Edit, Bash, Glob, Grep
---

# /new-service — 새 FDS 도메인 서비스 스캐폴드

FDS 컨벤션(`docs/architecture/overview.md`, ADR 0003·0006·0007·0008)에 맞춰 새 Spring 도메인 서비스 모듈
하나를 **도메인 코드 없이 골격만** 만든다. 서비스는 **다른 서비스의 상태를 Kafka 이벤트로만 바꾸고**,
동기 호출은 조회에만 쓴다(OpenFeign 미사용, `@HttpExchange`).

> 시뮬레이션 앱(`simulation/*`, FDS 바깥이라 Config 규칙이 다르다, ADR-0013)과 플랫폼 앱(`platform/*`)은 이 커맨드의 대상이 아니다.

## 입력

- 서비스 이름: **`$1`** (예: `case`, `velocity`). 접미사 `-service` 는 붙이지 않는다.
  - 없으면 사용자에게 물어본다.
  - 모듈 디렉터리 = `services/<name>-service/{domain,app}`,
    패키지 = `com.gijun.fds.<nameCamel>`(하이픈 제거·소문자 한 단어. 예: `rule-admin` → `ruleadmin`),
    클래스 = `<NamePascal>ServiceApplication`.

## 절차 (순서대로)

### 0. 사전 점검
- `services/<name>-service/` 가 이미 있으면 중단하고 사용자에게 알린다(덮어쓰기 금지).
- **복사할 표준 서비스가 있는지 확인한다.** `services/detection-service/` 가 없으면(= 첫 서비스를 아직
  사용자가 만들지 않았으면) **중단**한다. 첫 서비스는 사용자가 직접 만들고, 이 커맨드는 그 모양을 복제한다.
- **새 서비스가 정말 필요한지 먼저 묻는다.** N100 홈서버라 JVM 하나가 곧 메모리 예산이다(ADR-0008).
  새 기능은 먼저 detection-service / alert-service 중 어디에 속하는지 본다.
- **다음 빈 포트:** `config-repo/*.yml` 의 `server.port` 를 모두 읽어(`Glob` + `Grep`)
  도메인 서비스 대역(`19310`~`19319`, 현재 detection 19310 · alert 19312) 중 가장 큰 값 **+ 2** 를 쓴다.
  대역이 다 차면 중단하고 사용자와 포트 배정을 다시 정한다.
  플랫폼(1930x)과 시뮬레이션(1932x) 대역은 건너뛴다. ADR-0008 포트 표도 같이 갱신한다.
- **Kafka 를 구독하는가 / 발행하는가**를 확인한다. 둘 중 하나라도 하면 10단계를 함께 진행한다.

### 1. Gradle 모듈 생성
- `services/<name>-service/domain/build.gradle.kts`: `services/detection-service/domain/build.gradle.kts` 를 복사한다.
  **Spring·Exposed·Kafka 의존을 넣지 않는다**(순수 Kotlin).
- `services/<name>-service/app/build.gradle.kts`: `services/detection-service/app/build.gradle.kts` 를 복사한다.
  빼먹으면 안 되는 의존성:
  - `implementation(project(":services:<name>-service:domain"))`
  - `implementation(project(":libs:shared"))`, `implementation(project(":libs:contracts"))`
  - `runtimeOnly("org.postgresql:r2dbc-postgresql")` — **드라이버는 이것 하나뿐이다.** 마이그레이션
    라이브러리(Flyway 등)를 넣지 마라. JDBC 가 딸려 들어온다. `spring-boot-starter-data-r2dbc` 도 넣지 않는다.
  - Config client. **Eureka client는 넣지 않는다** (ADR-0014).
  - `testImplementation(testFixtures(project(":libs:shared")))` — embedded-postgres `TestDatabase`.

### 2. `…/app/src/main/kotlin/com/gijun/fds/<pkg>/<Pascal>ServiceApplication.kt`

```kotlin
package com.gijun.fds.<pkg>

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@ConfigurationPropertiesScan
@SpringBootApplication
class <Pascal>ServiceApplication

fun main(args: Array<String>) {
    runApplication<<Pascal>ServiceApplication>(*args)
}
```

### 3. `…/app/src/main/resources/application.yml` (부트스트랩: 식별자 + Config 주소만)

```yaml
spring:
  application:
    name: <name>-service
  config:
    import: configserver:${CONFIG_SERVER_URL:http://localhost:19301}
```

### 4. `config-repo/<name>-service.yml` (중앙 설정: 포트 / DB / 컨슈머 그룹만)

```yaml
server:
  port: <PORT>

fds:
  db:
    url: r2dbc:postgresql://${<UPPER>_DB}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}

spring:
  kafka:
    consumer:
      group-id: ${KAFKA_GROUP_<UPPER>:<name>-service}
```

> Kafka 직렬화·Redis·서비스 주소(`fds.services.<svc>.url`) 공통 설정은 `config-repo/application.yml`(공통)에 있다. 여기에 다시 쓰지 않는다.
> 새 서비스 주소는 공통 `application.yml`(배포값 `http://fds-<name>-service:<PORT>`)과 `application-local.yml`(`http://localhost:<PORT>`)에 추가한다 (ADR-0014).
> 서비스마다 직렬화를 다르게 설정하면 같은 이벤트를 서로 다르게 해석하게 되고, 그 순간 계약이 깨진다(ADR-0007).
> 시크릿(webhook URL 등)은 평문으로 두지 않는다. 환경변수(`${ENV_NAME}`)로만 둔다. `{cipher}`는 쓰지 않는다 (ADR-0008).

생성 후에는 `.env.example` 과 `deploy/docker-compose.yml` 의 해당 서비스 environment 에 `<UPPER>_DB` 를 추가해야
부팅된다는 점을 안내한다. 값은 **`host:port/database` 만** 적는다. 스킴은 위 yml 이 붙인다.
**`infra/init-databases.sql` 목록에도 `fds_<pkg>` 를 추가한다.**

### 5. `infra/db/<name>-service/V1__init.sql` (마이그레이션 베이스라인)

`infra/db/detection-service/V1__init.sql` 에서 `processed_event`(멱등 처리) 부분만 가져온다.
**Kafka 를 구독하는 서비스라면 이 테이블은 선택이 아니다.** 도메인 테이블은 설계가 확정된 뒤 `V2__*.sql` 부터 이어 붙인다.

> 앱 안(`src/main/resources`)에 두지 않는다. 서비스는 스키마를 올리지 않고, 이 SQL 은 사람이 직접 적용한다.
> 파일 이름은 Flyway 규칙(`V<번호>__<설명>.sql`)을 따르지만, Flyway 라이브러리는 쓰지 않는다.

### 6. 헥사고날 패키지 골격 (빈 디렉터리 + `.gitkeep` 만)

```
domain/src/main/kotlin/com/gijun/fds/<pkg>/          (model, rule, policy …)
app/src/main/kotlin/com/gijun/fds/<pkg>/
├─ application/{port/inbound, port/outbound, handler, dto}
└─ infrastructure/{adapter/inbound/{web,message}, adapter/outbound/{persistence,message,cache,client}, config}
```

Konsist 아키텍처 테스트(`domain` → Spring 금지, 의존 방향)는 detection-service 의 것을 복사해 패키지만 바꾼다.

### 7. `settings.gradle.kts` 등록
```kotlin
include("services:<name>-service:domain", "services:<name>-service:app")   // <역할>.  <PORT> / fds_<pkg>
```

### 8. `config-repo/api-gateway.yml` 라우트 (운영자 API 를 노출할 때만)
```yaml
            - id: <name>
              uri: ${fds.services.<pkg>.url}
              predicates:
                - Path=/api/<복수형>/**
```
기본은 **노출하지 않는다.** 노출하면 인증 필터 화이트리스트에 넣지 않았는지 확인한다.

### 9. 배포 등록
- `deploy/docker-compose.yml` 에 서비스 블록을 추가한다. detection-service 블록을 복사해 DB URL·포트·`mem_limit` 을 바꾼다.
- 공용 Dockerfile 의 의존성 캐시 레이어에 새 `build.gradle.kts` COPY 를 추가한다.
- Pinpoint agent 환경변수(`applicationName=<name>-service`)를 넣는다.

### 10. ★ Kafka 참여 서비스라면 (해당할 때만, 그러나 반드시)
1. **`libs/contracts` 에 계약을 먼저 정의한다.** 토픽 상수(`{도메인}.{이벤트}.v{N}`)와 페이로드를 추가한다.
   계약 없이 리스너부터 만들면 "누가 발행하는지 모르는 토픽"이 생긴다.
2. 파티션 키를 정한다. 사용자 단위 순서가 필요하면 `userId`.
3. 클라이언트는 `spring-kafka` 다(ADR-0009, Reactor Kafka 미사용). 리스너 adapter 는 detection-service 의 구성
   (수동 ack, concurrency ≤ 파티션 수, `DefaultErrorHandler` + DLT)을 그대로 복사한다.
4. `docs/architecture/overview.md` 의 컨텍스트 다이어그램과 서비스 표를 갱신한다.

### 11. 마무리 안내 (사용자에게 출력)
- IDE Gradle 새로고침(또는 `.\gradlew.bat :services:<name>-service:app:build`).
- 공유 Postgres 에 `fds_<pkg>` database 를 만들고 `V1__init.sql` 을 적용해야 한다.
- gateway 라우트를 바꿨다면 Config 반영 후 gateway 를 재시작해야 한다.
- 생성 요약: 모듈 / 포트 / 패키지 / DB / 라우트 / Kafka 참여 여부를 표로 보고한다.
- 도메인 코드(model / handler / adapter)는 **사용자가 채운다.** 이 커맨드는 골격까지만 만든다.

**주의:** 도메인 로직·Table·WebAdapter 는 만들지 않는다. 다른 모듈의 기존 코드는 수정하지 않는다(추가만 한다).
단 10단계의 `contracts` 변경은 예외다.
