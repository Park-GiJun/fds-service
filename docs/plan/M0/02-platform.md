# M0-02. 플랫폼 · 골격 마무리 · 스파이크

> 근거: CLAUDE.md, [overview](../../architecture/overview.md), ADR 0006 · 0008 · 0009 · 0010 · 0014 · 0017 · 0018. 01과 병렬로 진행할 수 있다. 12단계(S5)만 01의 10단계(fake-pg 발행 확인) 뒤다.
> 끝나면: M0 DoD의 build · gateway · Kafka trace · 스파이크 항목이 닫힌다.

## 단계

### 골격
- [ ] 1. Konsist 규칙 (`libs/shared` testFixtures 또는 루트 테스트 모듈). domain 패키지 의존 금지(Spring · Exposed · Kafka · Jackson · `libs/shared` · 같은 앱 `application`/`infrastructure`/`shared`(`shared/domain/exception`은 허용))가 첫 규칙이다 (ADR-0019, 모듈 분리 검사 `fds.domain`을 대신한다) (사용자)
  - `..domain..`은 `org.springframework`, `org.jetbrains.exposed`, `org.apache.kafka`를 import하지 않는다
  - `..application..`은 `..infrastructure..`를 import하지 않는다
  - `@KafkaListener`는 `..adapter.inbound.message..`에만, `KafkaTemplate`은 `..adapter.outbound.message..`에만 쓴다
  - `@Transactional` 사용 금지 (ADR-0006)
  - `..application..`에서 허용하는 Spring 어노테이션은 핸들러의 `@Service`뿐이다
  - `@Value` 금지, `!!` 금지, `GlobalScope` 금지 (컨벤션 §4 · §5 · §8)
  - `libs/contracts`에 Spring · Kafka 의존이 없다
- [ ] 2. `libs/shared`의 `fds-common.yml` (ADR-0017): Kafka 직렬화 · acks · idempotence, consumer `allow.auto.create.topics=false`, Redis, actuator 노출 범위. 시크릿은 `${ENV_NAME}` 자리표시자로만 (사용자)
- [ ] 3. `api-gateway`: Spring Cloud Gateway **Server WebFlux**, 라우트 1개(hello-service) `uri: ${fds.services.<svc>.url}`(배포값 `http://fds-<module>:<port>`), `application-local.yml`은 `http://localhost:<port>`. 서비스별 yml에는 포트 / DB / group-id만 둔다. 운영자 인증은 M3 이후 (사용자)
- [ ] 4. `hello-service`(스파이크용, `spike/`)를 홈서버에 띄우고 gateway 라우팅 확인 (사용자)
- [ ] 4-1. `libs/shared` `GlobalExceptionHandler`: `ServerWebInputException`(본문 · 헤더 · 파라미터 형식 오류) → 400 `INVALID_REQUEST` + 고정 문구 (code-convention §6). 지금은 500 `INTERNAL_ERROR`가 된다. 그 밖의 `ResponseStatusException`(404 · 405 · 415)이 자기 상태 코드로 나가는지도 테스트로 확인하고, 500이 되면 같이 고친다 (사용자)

### infra / deploy
- [ ] 5. `infra/db/README.md`: 적용 순서와 방법 (사람이 직접 적용) (Claude)
- [ ] 6. `infra/db/<service>/V1__init.sql`: `processed_event` 베이스라인만 (도메인 표는 M1~M3) (사용자)
- [ ] 7. `deploy/docker-compose.yml`에 gateway 등록: 호스트 노출은 gateway만, 서비스별 `mem_limit`(ADR-0008), trace를 보내는 서비스만 `lab-otlp` (사용자)
- [ ] 8. 루트 `.env.example`이 필요한지 정한다. `deploy/.env.example`은 있다. 자격증명 키만 적고 fallback 기본값을 두지 않는다 (사용자 결정)
- [ ] 9. Dockerfile BuildKit Gradle 캐시: Jenkins `ci-jenkins`에 buildx를 넣을지 정한다. 넣지 않으면 캐시 없이 간다 (지금 상태) (사용자 결정)

### 스파이크 (우선순위 S7 → S2 → S5 → S6)
- [ ] 10. S7 Redisson (통과 기준은 [M0](../M0-bootstrap.md#스파이크)) (사용자)
- [ ] 11. S2 ② 이벤트 루프 블로킹 경고 (① 표 왕복은 fake-pg `PaymentLedgerTableTest`로 확인했다) (사용자)
- [ ] 12. S5 Kafka trace: fake-pg 발행(`template.observation-enabled=true`) → `hello-service`(4단계)의 `payment.transaction.authorized.v1` 리스너가 한 trace. 리스너는 `runBlocking(MDCContext())` 경계로 쓰고(ADR-0009) 로그에 `traceId`가 찍히는지도 본다. 선행: 01의 10단계 (사용자)
- [ ] 13. S6 N100 메모리 실측 → `mem_limit` 확정. 가용 메모리가 17.4GB에서 약 14GB로 줄었으니 FDS 예산도 다시 계산한다 (ADR-0008) (사용자 실측, Claude ADR)

### 정리
- [ ] 14. `fds.ktor-app` 플러그인 · 버전 카탈로그의 Ktor 항목 삭제 (사용자)
- [ ] 15. 홈서버 브로커의 `fds.platform.bus` 토픽 삭제 (사용자)
- [ ] 16. 로컬 `infra/compose.yaml`의 Kafka 이미지 4.0.2를 홈서버 4.4.0과 맞출지 정한다 (사용자 결정)
- [ ] 16-1. 스파이크가 끝나면 `hello-service`를 지우거나 `spike/`에 격리된 채인지 다시 본다 (M0 DoD "스파이크용 코드" 항목) (사용자)

### 문서 (Claude)
- [ ] 17. 스파이크 결과를 받아 ADR 0001 · 0006 · 0008 · 0009 · 0010 개정
- [ ] 18. 골격이 끝난 뒤 CLAUDE.md를 실제 경로 · 클래스명에 맞춰 개정
- [ ] 19. 골격 리뷰: Konsist 규칙, convention plugin 중복, 시크릿 누출
