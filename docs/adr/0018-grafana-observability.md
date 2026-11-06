# ADR-0018. Pinpoint를 쓰지 않고 lab-server Grafana 스택(Loki · Tempo)으로 관측한다

- 상태: Accepted · 2026-11-07 (사용자 결정)
- 관련: ADR-0001(리스크 절), ADR-0008, ADR-0009, ADR-0013, ADR-0014
- Supersedes: ADR-0008의 Pinpoint 항목(실측 환경 · 결정 · 리스크 · Phase 0 후속 결정 2)

## 맥락
ADR-0001 · ADR-0008은 홈서버 Pinpoint 3.1.1에 agent를 붙여 trace를 보기로 했다. 그러나 agent는 아직 이미지에 넣지 않았고(M0 §7 Dockerfile), 스파이크 S1 · S5도 하지 않았다.
2026-11-07 홈서버를 확인했을 때 **Pinpoint 컨테이너가 없었다.** 대신 lab-server compose가 Grafana · Loki · Prometheus · Alloy를 띄우고 있다(네트워크 `lab-observe`).
Alloy는 `discovery.docker`로 **호스트의 모든 컨테이너** stdout을 모아 Loki로 보내고 `project` · `service` · `container` 레이블을 붙인다. fds 컨테이너 로그도 설정 없이 이미 Loki에 들어간다.
Tempo는 없고, Alloy에는 trace(OTLP) 경로가 없다.

traffic-bot `/carry`(SIM001 §5.5)에서 봇 → fake-pg 요청이 한 trace로 이어지는지 traceId로 확인하려는 요구가 생겼다.

## 결정
- **Pinpoint agent를 쓰지 않는다.** Dockerfile에 agent를 넣지 않고, env `PINPOINT_COLLECTOR_HOST` · Pinpoint Docker 네트워크 · `applicationName`/`agentId` 규칙을 없앤다.
- **관측 인프라는 lab-server가 소유한다.** Grafana · Loki · Prometheus · Alloy · (새로) Tempo는 lab-server 저장소에서 띄우고 설정한다. fds-service는 띄우지 않고 보내기만 한다. 로그 · trace 수집 설정 변경은 lab-server 작업이다.
- **로그**: 앱은 stdout에 **JSON 구조화 로그**(Boot structured logging)를 찍는다. Alloy가 docker 로그를 모아 Loki로 보낸다. 앱에 Loki 의존(appender)을 넣지 않는다. 로그에는 MDC의 `traceId` · `spanId`와 기존 MDC 키(naming §9)가 필드로 들어간다.
- **Trace**: **Micrometer Tracing + OpenTelemetry bridge**로 span을 만들고, OTLP로 lab-server Alloy(`otelcol.receiver.otlp`)에 보낸다. Alloy가 Tempo로 넘긴다. Grafana에서 Loki 로그의 `traceId` → Tempo trace로 잇는다.
  - 전파는 **W3C `traceparent`** 헤더다. HTTP는 Boot가 관리하는 `WebClient.Builder`로 만든 클라이언트(ADR-0003 · ADR-0013)가 자동으로 붙인다. Kafka는 spring-kafka observation(`template` · `listener`의 `observation-enabled`)으로 레코드 헤더에 싣는다.
  - 코루틴 경계에서 observation을 잇는 방법(`runBlocking(MDCContext())` 경계 · WebFlux `suspend` 핸들러)은 **스파이크 S1**에서, Kafka producer → consumer 전파는 **S5**에서 확정한다.
  - HTTP가 아닌 입구(Discord 명령)는 자동 계측이 없으므로 inbound adapter가 observation을 직접 연다. application · domain은 tracing API를 모른다.
  - OTLP 엔드포인트는 env `OTLP_TRACING_ENDPOINT`로 받고 기본값을 두지 않는다. 샘플링 비율은 설정으로 받는다(M0는 1.0. 따라잡기 구간의 거래량을 보고 M1에서 다시 정한다).
  - 공통 설정은 FDS 서비스는 `libs/shared`의 `fds-common.yml`, 시뮬레이션 앱은 자기 `application.yml`에 둔다(ADR-0013 · ADR-0017).
- **관측 실패는 앱 동작에 영향을 주지 않는다.** Tempo · Alloy가 죽어도 span 내보내기만 실패하고 요청 · 탐지는 그대로 진행한다. F001 불변식 5(fail-open 금지)는 탐지 데이터 경로에 대한 것이고 관측 경로에는 해당하지 않는다.
- `txnId` 등 도메인 식별자 MDC(code-convention §7)는 그대로 둔다. trace가 끊긴 구간은 `txnId`로 잇는다.
- 메트릭(Prometheus)은 이 ADR의 범위가 아니다. actuator `prometheus` 노출과 scrape 설정은 필요할 때 따로 정한다.

## 선행 작업 (lab-server, 2026-11-07 작성)
- Tempo 2.10.10 추가(단일 바이너리, local 저장, 보관 72시간). Grafana 데이터소스 등록: Loki 로그의 JSON 필드 `traceId` · `trace_id` · `trace.id`(32자 hex) → Tempo 링크, Tempo span → 같은 traceId의 Loki 로그
- Alloy에 OTLP 수신(gRPC 4317 · HTTP 4318) → batch → Tempo 경로 추가
- **네트워크: `lab-otlp`(lab-server 소유, Alloy만 붙어 있다).** fds 배포 compose는 이 네트워크를 external로 붙이고 `OTLP_TRACING_ENDPOINT=http://lab-alloy:4318/v1/traces`(OTLP/HTTP)로 보낸다. `lab-observe`에는 붙지 않는다. Loki · Tempo · Grafana에 바로 닿지 않게 하려는 것이다
- 홈서버 격리 네트워크에서 확인: OTLP/HTTP span 1건 → Alloy 200 → Tempo 조회 200

## 대안
- **Pinpoint 유지**: 홈서버에 이미 없고, JDK 25 · WebFlux · coroutine 계측이 검증되지 않았다(S1 미수행). agent 이미지 관리와 collector 버전 고정이 따로 든다.
- **Loki만(Tempo 없음)**: 컨테이너가 하나 덜 들지만 구간별 지연과 서비스 지도를 볼 수 없다. 사용자가 Tempo까지 두기로 했다.
- **앱이 Loki로 직접 push(loki4j appender)**: 수집기가 필요 없지만 앱마다 Loki 주소 · 의존성이 생기고, 이미 모든 컨테이너를 모으는 Alloy와 중복된다.
- **OpenTelemetry Java agent(`-javaagent`)**: 계측 범위는 넓지만 Pinpoint와 같은 agent 관리 비용이 생기고, Boot의 Micrometer observation과 이중 계측이 된다.

## 결과
- Dockerfile이 단순해지고(agent 다운로드 없음), M0 DoD의 trace 확인은 "Grafana(Tempo)에서 trace가 보이고 Loki에서 같은 `traceId`로 로그가 묶인다"로 바뀐다.
- fds-service의 trace 확인은 lab-server의 Tempo · Alloy 작업에 의존한다. 그 전까지는 로그의 `traceId`만으로 이어서 본다.
- 앱에 tracing 의존성과 설정이 들어간다. (2026-11-07 확인) 의존성은 `spring-boot-starter-opentelemetry`(Micrometer Tracing OTel bridge + OTLP exporter, BOM 관리), 키는 `management.opentelemetry.tracing.export.otlp.endpoint` · `management.tracing.sampling.probability`, `spring.reactor.context-propagation=auto`. 이 starter는 OTLP 메트릭도 내보내므로 `management.otlp.metrics.export.enabled=false`로 끈다.
- 코루틴에서 traceId 읽기와 observation 넘기기는 `libs/shared`의 `TraceIds`가 한다. ThreadLocal 대신 코루틴의 `ReactorContext`에 든 observation(`ObservationThreadLocalAccessor.KEY`)을 쓴다. WebFlux 서버 observation과 WebClient가 둘 다 이 키를 읽고 쓰기 때문이다.
- **로그 MDC (2026-11-07, S1 ②).** HTTP로 들어온 suspend 핸들러는 Spring 7이 `PropagationContextElement`로 MDC `traceId`를 코루틴에 이어 준다(`delay` 뒤 · 다른 dispatcher에서도 유지, `MdcProbeWebAdapter` 테스트). HTTP가 아닌 입구(Discord)는 직접 이어야 한다. `TraceIds.coroutineContextOf(observation)`이 observation scope를 잠깐 열어 `PropagationContextElement`로 캡처한 뒤 바로 닫고, `ReactorContext`(WebClient용)와 합쳐 돌려준다. 입구 어댑터는 로그까지 이 컨텍스트 안에서 찍는다. logstash JSON에는 `traceId` · `spanId`가 최상위 필드로 들어간다.
- 관측 컨테이너의 메모리는 lab-server 예산이고, fds 예산(ADR-0008)에는 넣지 않는다.
