# ADR-0014. 서비스 디스커버리(Eureka)를 쓰지 않고 고정 URL로 찾는다

- 상태: Accepted · 2026-10-29 (사용자 결정)
- 개정: [ADR-0003](0003-sync-inter-service-client.md)의 "Eureka 서비스 ID로 찾는다", [ADR-0008](0008-homeserver-infra.md)의 포트·`mem_limit` 표
- 관련: ADR-0001, M0 계획 §5 · S6

## 맥락
- N100 홈서버에서는 **메모리가 가장 큰 제약**이다. ADR-0008 초안에서 `discovery-server`가 512m를 차지한다. FDS 상주 JVM 7개 중 하나다.
- 서비스마다 인스턴스는 **1개**이고 늘릴 계획이 없다. 모든 앱이 compose 하나(`fds-net`)에 있어서 Docker DNS로 서로를 찾을 수 있다.
- Eureka가 하는 일 가운데 실제로 쓰는 것은 주소 찾기뿐이다. 이 주소를 쓰는 곳은 두 군데다. gateway 라우트(`lb://`)와, 아직 없는 서비스 간 조회 클라이언트(ADR-0003, Phase 1에는 없음)다.
- Config 클라이언트는 이미 Eureka가 아니라 URL(`CONFIG_SERVER_URL`)로 Config Server를 찾는다.

## 결정
- **`platform/discovery-server` 모듈과 모든 `spring-cloud-starter-netflix-eureka-client` 의존성을 없앤다.** 포트 19300은 비워 둔다.
- **서비스 주소는 설정 키 `fds.services.<svc>.url`로 준다.** (2026-11-02, ADR-0017) 값은 호출하는 앱의 yml에 적는다. 지금은 gateway뿐이다.
  - 배포: compose 서비스 이름(naming §12 `fds-<module>`) + 포트. 예: `fds.services.alert.url: http://fds-alert-service:19312`
  - 로컬(IDE 실행): `local` 프로필(`application-local.yml`)에서 `http://localhost:<port>`로 덮는다
- **gateway 라우트는 `uri: ${fds.services.<svc>.url}`** 로 쓴다. `lb://`는 쓰지 않는다.
- **서비스 간 조회 클라이언트(ADR-0003)는 `@LoadBalanced` 없이 `WebClient.Builder.baseUrl(fds.services.<svc>.url)`** 로 만든다. `spring-cloud-starter-loadbalancer`는 넣지 않는다. timeout을 명시하는 규칙은 그대로다.
- 살아 있는지 확인하고 재시작하는 일은 레지스트리가 아니라 compose `healthcheck` + `restart`가 맡는다.

## 대안
- **Eureka 유지**: 인스턴스를 늘릴 때 설정을 바꾸지 않아도 된다. 하지만 인스턴스가 하나뿐이라 그 이점을 쓸 일이 없고, 512m와 기동 순서 의존(레지스트리가 먼저 떠야 함)만 남는다.
- **SimpleDiscoveryClient** (`spring.cloud.discovery.client.simple.instances`): `lb://`와 `@LoadBalanced`를 그대로 두고 정적 목록만 config에 적는다. ADR-0003의 모양은 유지되지만 LoadBalancer 의존성과 간접층이 남는다. 인스턴스를 늘려야 할 때 이 방식으로 옮긴다.
- **Consul 등 외부 레지스트리**: 컨테이너가 하나 더 생겨 메모리를 아끼려는 목적과 맞지 않는다.

## 결과
- FDS `mem_limit` 초안 합계가 약 4.3GB에서 **약 3.8GB**로 준다. 실측은 S6에서 한다.
- 레지스트리가 없어서 기동 순서 의존이 Config Server뿐이다 (2026-11-02 ADR-0017로 그것도 없어졌다).
- 인스턴스를 늘리면 주소 설정을 바꿔야 한다. 그때는 SimpleDiscoveryClient나 레지스트리를 다시 검토한다 (새 ADR).
- Eureka 대시보드가 없어진다. 서비스 상태는 actuator `health`와 Grafana(Loki · Tempo, ADR-0018)로 본다.
