# ADR-0008. 홈서버 공유 인프라 사용 규칙

- 상태: Accepted · 2026-10-16 (개정: Phase 0 점검 결과 반영)

## 맥락
PostgreSQL, Redis, Kafka, Pinpoint가 홈서버(Intel N100, 32GB)에 이미 올라가 있다. ticket, rally, trading, wms, lab 등 여러 프로젝트가 같은 인프라를 공유한다.

### 실측 환경 (2026-10-16 Phase 0, 읽기 전용 점검)
| 자원 | 사실 |
|---|---|
| Kafka | 컨테이너 `infra-kafka` (apache/kafka **4.4.0**, 2026-11-01 업그레이드, 이전 4.0.2. KRaft, broker 겸 controller). **브로커 1대 → RF 상한 1**. `auto.create.topics.enable=true`, 기본 `num.partitions=1`, retention 7일, `min.insync.replicas=1`. 접속은 내부 `kafka:9092`, 외부 `:9094`. 로그는 영속 볼륨 `infra_kafka_logs`(`/var/lib/kafka/data`)에 저장한다. **업그레이드 때 토픽 · 메시지 · 컨슈머 오프셋이 전부 삭제되어 복구할 수 없다.** 2026-11-02 Jenkins 잡 `fds-service`로 `create-topics.sh`의 9개를 다시 만들었고, 파티션 수 · `retention.ms=604800000` · `min.insync.replicas=1`을 토픽별로 확인했다 |
| PostgreSQL | `infra-postgres` (pgvector/pgvector:pg16). **`postgres` 롤이 없다.** CREATEDB 가능한 계정은 superuser 하나뿐 (`.env`의 `DB_ADMIN_USER`) |
| Redis | `infra-redis` (redis 8, 호스트 6380, requirepass). 기존 키는 `orderbook:*`뿐이고, `fds:*`와 충돌하지 않는다 |
| Pinpoint | 3.1.1 (서버 JDK 17). collector `pinpoint-collector`: 9991 agent, 9992 stat, 9993 span. 전용 Redis(6381)가 따로 있다 |
| 메모리 | 31.8GB 중 가용 약 17.4GB. FDS 예산은 **최대 약 8GB**로 잡는다 (4~6GB는 여유로 남긴다). (2026-11-02) Pinot 스택 때문에 가용이 약 14GB로 줄었다. 예산을 다시 계산해야 한다 |
| 포트 | 193xx 대역 전부 비어 있음 |

## 결정
| 자원 | 규칙 |
|---|---|
| 네트워크 | 배포 compose는 `fds-net`(내부) + `infra-net`(external) + Pinpoint Docker 네트워크(external, collector 연결 전용) |
| PostgreSQL | DB-per-service: `fds_detection`, `fds_alert`, `fds_fakepg`. database 생성은 admin 계정(`DB_ADMIN_USER`)으로 `infra/init-databases.sql`을 실행한다(`-U $DB_ADMIN_USER`, lab 주석의 `-U postgres`는 이 인스턴스에서 동작하지 않는다). 표는 `infra/db/<service>/`로 만든다. DB URL 환경변수는 서비스별로 따로 둔다 |
| DB 계정 | **앱은 superuser로 붙지 않는다.** 전용 롤 `fds_app`(LOGIN, NOSUPERUSER, NOCREATEDB, NOCREATEROLE)이 `fds_*` DB의 소유자이고, 앱은 이 롤로만 접속한다. admin superuser(`DB_ADMIN_USER`)는 DB·롤 생성에만 쓴다 |
| Redis | `infra-redis`만 쓴다. key prefix **`fds:`**. **Pinpoint 전용 Redis(6381)는 쓰지 않는다** |
| Kafka | 토픽 접두어는 `payment.*`, `fds.*`, `sim.*`. **RF=1**. 클라이언트는 `spring-kafka` (ADR-0009) |
| 토픽 생성 | 브로커가 자동 생성을 켜 두었고 기본 파티션이 1이다. 그래서 **앱보다 먼저 `infra/kafka/create-topics.sh`를 실행한다.** 앱 쪽 방어: ① consumer `allow.auto.create.topics=false` ② 기동 시 AdminClient로 필수 토픽의 존재 여부와 **파티션 수**를 검사하고, 다르면 부팅 실패 (아래 리스크 참고) |
| 포트 대역 | **`193xx`** |
| 시크릿 | **환경변수로 통일**: `deploy/.env`(미추적) + `.env.example`. yml에는 `${ENV_NAME}` 자리표시자만 둔다. fallback 기본값을 두지 않는다. 호스트 IP와 계정명도 저장소에 커밋하지 않는다 |
| Pinpoint | agent 버전은 collector와 같은 **3.1.1로 고정**한다. 이미지에 넣고 `-javaagent` + `applicationName`/`agentId`를 env로 준다. collector는 Pinpoint Docker 네트워크 안의 `pinpoint-collector`로 접속한다. 주소는 env `PINPOINT_COLLECTOR_HOST` 하나로 둔다 (기본값 없음) |

## 포트 배정
| 서비스 | 포트 | `mem_limit` (초안) |
|---|---|---|
| ~~discovery-server (Eureka)~~ | ~~19300~~ 비워 둠 | - (2026-10-29 제거, [ADR-0014](0014-no-service-discovery.md)) |
| ~~config-server~~ | ~~19301~~ 비워 둠 | - (2026-11-02 제거, [ADR-0017](0017-no-config-server.md)) |
| api-gateway | 19302 | 512m |
| detection-service | 19310 | 1024m |
| alert-service | 19312 | 768m |
| fake-pg | 19320 | 512m |
| traffic-bot | 19322 | 512m |
| **합계** | | **약 3.3GB** (8GB 예산 이내. Config Server 제거 전 약 3.8GB) |

실측은 스파이크 S6에서 하고, 결과에 따라 이 표를 고친다. JDK 기본값이면 최대 힙은 limit의 25%다.

## 리스크
- **토픽 자동 생성과 파티션 수.** 생성 스크립트보다 앱이 먼저 토픽을 건드리면 파티션 1개짜리 토픽이 생긴다. 나중에 파티션을 늘리면 `hash(userId) % N`이 바뀌어서, 늘리는 순간 **같은 사용자의 이벤트가 다른 파티션으로 가고 순서 보장이 깨진다** (ADR-0005, F001 §4.1). 그래서 파티션 수는 처음에 정하고 바꾸지 않는다. 바꿔야 하면 새 토픽(`v{N+1}`)으로 옮긴다.
- **RF=1.** 브로커 디스크가 유실되면 이벤트도 사라진다. 학습/개인 프로젝트라 감수하되, evaluation 테이블(Postgres)을 replay 원천으로 쓸 수 있게 둔다.
- **Pinpoint 이미지가 `latest` 태그다.** 홈서버에서 이미지를 갱신하면 collector 버전이 바뀌고 agent 3.1.1과 어긋날 수 있다. 인프라 쪽에서 태그를 고정하는 것을 권장한다.
- **Kafka 외부 리스너(9094)가 공인 IP로 열려 있다.** PLAINTEXT에 인증 없이 인터넷에 노출되어 있다면, 누구나 `payment.*` 토픽에 가짜 거래를 넣을 수 있다. 방화벽으로 허용 IP를 제한하거나 SASL을 붙이는 것을 권장한다 (인프라 쪽 결정).

## Phase 0 후속 결정 (2026-10-16, 사용자 확정)
1. **기존 `fds_transaction`, `fds_alert` DB는 삭제한다** (이전 fds 프로젝트 잔재, 0건). 그다음 `fds_detection`, `fds_alert`, `fds_fakepg`를 새로 만든다.
2. **Pinpoint는 Docker 네트워크로 연결한다.** FDS 컨테이너를 Pinpoint 네트워크에 external로 붙이고 `pinpoint-collector`로 접속한다.
3. **앱 전용 DB 계정 `fds_app`을 새로 만든다.** 새 DB의 소유자는 `fds_app`이다. 비밀번호는 `.env`에만 둔다.
