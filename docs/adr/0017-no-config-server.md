# ADR-0017. Config Server와 Spring Cloud Bus를 쓰지 않는다

- 상태: Accepted · 2026-11-02 (사용자 결정)
- 관련: ADR-0007, ADR-0008, ADR-0012, ADR-0014

## 맥락
Config Server를 쓰는 앱은 gateway, detection, alert 셋이고 환경은 홈서버 하나다. 혼자 개발하고 운영하며, 배포는 compose다.
가장 큰 사용 이유는 룰 임계값을 재배포 없이 바꾸는 것이었다. 하지만 임계값 변경은 ADR-0012대로 PR에서 사람이 버전을 올리는 일이라 급하지 않고, detection이 재시작해도 거래는 Kafka에 남아 누락되지 않는다.
`config-repo/`와 서비스 yml은 아직 만들지 않았고, `platform/config-server`는 진입점만 있다.

## 결정
- **`platform/config-server`, `spring-cloud-starter-config`, `spring-cloud-starter-bus-kafka`, 토픽 `fds.platform.bus`를 없앤다.** 포트 19301은 비워 둔다. Spring Cloud는 Gateway에만 쓴다.
- **설정은 앱의 `application.yml` + env다.** 시크릿 규칙(ADR-0008)은 그대로다. yml에는 `${ENV_NAME}` 자리표시자만 두고 fallback 기본값을 두지 않는다.
- **FDS 서비스의 공통 설정은 `libs/shared`의 `fds-common.yml` 한 곳에 둔다.** Kafka 직렬화 · acks · idempotence, Redis, actuator 노출 범위가 들어간다. 서비스는 `spring.config.import: classpath:fds-common.yml`로 읽는다. 서비스 yml에는 포트, DB, group-id와 그 서비스만의 값을 둔다. "직렬화 설정은 한 곳"(ADR-0007)은 이렇게 지킨다.
- **서비스 주소 `fds.services.<svc>.url`은 호출하는 앱의 yml에 둔다.** 지금은 gateway뿐이다. gateway는 `libs/shared`에 의존하지 않으므로 공통 yml을 읽지 않는다. 로컬 값은 `application-local.yml`로 덮는다.
- **룰 임계값 `fds.rules.*`와 버전은 `services/detection-service/app/src/main/resources/application.yml`에 둔다.** 바꾸려면 PR 후 재배포한다.
- **룰셋 적용은 기동 때 한 번이다.** ADR-0012의 대장 검증과 거부 시 부팅 실패는 그대로이고, refresh 중 동작은 없어진다.
- 시뮬레이션 앱은 달라지지 않는다. 원래 Config Server에 붙지 않았고, 자기 `application.yml`에 설정을 둔다.

## 대안
- **Config Server 유지**: 재시작 없이 임계값을 바꿀 수 있지만 512m와 기동 순서 의존이 남고, 위 사용 조건에 맞지 않는다.
- **config-server와 gateway 통합**: 호스트에 노출되는 프로세스에 설정 API가 들어가고, gateway 재배포 동안 다른 서비스가 설정을 읽지 못한다.
- **Kubernetes ConfigMap**: compose만 쓰므로 해당하지 않는다.

## 결과
- FDS `mem_limit` 초안 합계가 약 3.8GB에서 **약 3.3GB**로 준다. 기동 순서 의존도 없어진다.
- 임계값을 바꾸면 detection이 재시작한다. 그동안 탐지는 지연되지만 누락되지는 않는다 (F001 불변식 5와 같다). 재시작 없는 변경이 필요해지면 새 ADR로 정한다.
- 공통 설정을 고치면 그것을 쓰는 서비스를 모두 다시 빌드해야 한다.
- 스파이크 S4는 없어진다.
- 홈서버 브로커에 이미 만든 `fds.platform.bus`는 사람이 지운다. `create-topics.sh`는 이제 만들지 않는다.
