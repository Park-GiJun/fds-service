# ADR-0003. 서비스 간 통신: OpenFeign 미사용, 쓰기는 Kafka · 읽기만 HTTP Interface

- 상태: **Accepted** · 2026-10-16

## 맥락
- 서비스는 WebFlux + coroutine이다. OpenFeign은 blocking 클라이언트이고, Spring Cloud OpenFeign은 reactive를 공식 지원하지 않는다.
- Spring Framework 7 / Boot 4에서는 `@HttpExchange` 인터페이스 + `@ImportHttpServices` 그룹 등록이 표준이다. 메서드가 `suspend`/`Mono`/`Flux`이면 WebClient로 non-blocking 호출을 한다.
- lab-server는 "다른 서비스의 상태 변경은 Kafka로만, 동기 호출은 조회에만"이라는 규칙으로 운영해 왔다.

## 결정
1. **OpenFeign은 쓰지 않는다.**
2. **다른 서비스의 상태를 바꾸는 일은 Kafka 메시지로만 한다.** 다른 서비스에 HTTP POST/PATCH/DELETE를 보내는 코드는 리뷰에서 반려한다.
3. 동기 호출은 **조회**에만 쓰고, `@HttpExchange` 인터페이스(`suspend fun`)로 선언한다.
   - ~~대상 주소는 Eureka 서비스 ID로 찾는다: `@LoadBalanced WebClient.Builder` + `http://alert-service` 형태.~~ (2026-10-29 개정, [ADR-0014](0014-no-service-discovery.md)) 대상 주소는 설정 `fds.services.<svc>.url`로 받고, `@LoadBalanced` 없이 `WebClient.Builder.baseUrl(...)`로 만든다.
   - 클라이언트 인터페이스는 `adapter/outbound/client/`에만 두고, application 계층은 port로만 본다.
   - timeout은 반드시 명시한다. 기본값에 기대지 않는다.

## 현재 적용 범위
Phase 1(F001)에는 서비스 간 동기 호출이 **없다.** 알림에 필요한 baseline은 이벤트에 snapshot으로 싣는다. 첫 적용 후보는 gateway의 운영자 조회 API 조합, 또는 Phase 2 pre-auth 스코어링이다.

## 기각한 대안
- OpenFeign + `Dispatchers.IO` 래핑: 이벤트 루프를 지킬 수는 있지만, reactive 스택을 쓰는 의미가 줄고 의존성만 늘어난다.
