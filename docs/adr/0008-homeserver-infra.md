# ADR-0008. 홈서버 공유 인프라 사용 규칙

- 상태: Accepted · 2026-10-16

## 맥락
PostgreSQL, Redis, Kafka, Pinpoint가 홈서버(N100)에 이미 올라가 있다. ticket, rally, trading, wms, lab 프로젝트가 같은 인프라를 공유한다 (`infra-net` 네트워크, 컨테이너 `infra-postgres` / `infra-redis` / `kafka`).

## 결정
| 자원 | 규칙 |
|---|---|
| 네트워크 | 배포 compose는 `fds-net`(내부) + `infra-net`(external) |
| PostgreSQL | DB-per-service: `fds_detection`, `fds_alert`, `fds_fakepg`. `infra/init-databases.sql`로 database만 만들고, 표는 `infra/db/<service>/`로 만든다. DB URL 환경변수는 서비스별로 따로 둔다 (하나로 합치지 않는다) |
| Redis | key prefix **`fds:`**. 호스트 포트는 6380, `requirepass` 사용 |
| Kafka | 토픽은 `payment.*`, `fds.*`, `sim.*` 접두어로 다른 프로젝트와 구분한다. 컨테이너 내부는 `kafka:9092`, 호스트는 `:9094`. 클라이언트는 `spring-kafka`, Reactor Kafka 미사용 (ADR-0009) |
| 포트 대역 | **`193xx`** (ticket 180xx, rally 188xx, trading 189xx, wms 191xx, lab 192xx와 겹치지 않게) |
| 시크릿 | `deploy/.env`(미추적) + `.env.example`. fallback 기본값을 두지 않는다. 값이 없으면 부팅 실패가 정상이다 |
| Pinpoint | FDS가 홈서버 Pinpoint에 agent를 **처음 붙이는** 프로젝트다. 이미지에 agent를 넣고 `-javaagent` + `applicationName`/`agentId`를 환경변수로 준다. collector 주소와 버전은 M0에서 확인한다 (JDK 25 호환 → ADR-0001) |

## 포트 배정 (초안)
| 서비스 | 포트 |
|---|---|
| discovery-server (Eureka) | 19300 |
| config-server | 19301 |
| api-gateway | 19302 |
| detection-service | 19310 |
| alert-service | 19312 |
| fake-pg | 19320 |
| traffic-bot | 19322 |

## 리스크: N100 메모리
lab은 JVM 수를 줄이려고 Eureka와 Config를 **뺐다**. FDS는 요구사항이므로 넣지만, 그만큼 JVM이 7개가 된다. lab의 `mem_limit: 1024m` 기준이면 최대 약 7GB다.
- 플랫폼 3종(Eureka, Config, Gateway)은 `mem_limit` 512m부터 시작하고 실측해서 조정한다.
- `traffic-bot`과 `fake-pg`는 시나리오를 돌릴 때만 띄운다.
- 실측 결과는 이 ADR에 추가한다.
