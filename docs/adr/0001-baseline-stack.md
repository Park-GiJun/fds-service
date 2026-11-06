# ADR-0001. 기본 스택

- 상태: Accepted · 2026-10-16 (개정: JDK 21 → 25, lab-server 툴체인과 통일)

## 맥락
"가능한 한 최신 Spring Boot에 맞춘다"가 요구사항이다. 2026-10 기준으로 Spring Boot 4.1.x가 최신 GA이고, 4.2는 2026-11 GA 예정(현재 M2)이다. Spring Cloud는 2025.1.x(Oakwood)가 Boot 4.0/4.1을 지원한다.
sibling 프로젝트 `lab-server`는 Boot 4.0.0 / Kotlin 2.3.0 / JDK 25 / Spring Cloud 2025.1.0을 쓰고, 이 조합으로 홈서버에서 운영 중이다.

## 결정
- Spring Boot **4.1.x** + Spring Cloud **2025.1.x**. 버전은 `gradle/libs.versions.toml` 한 곳에서 관리한다.
- Kotlin **2.3.x**. JVM_25 바이트코드 타깃을 지원하는 첫 라인이다.
- JDK **25** (Gradle toolchain, `gradle-daemon-jvm.properties`도 25로 고정). 이미지는 `eclipse-temurin:25-jre`.
- 4.2 / Paddington이 GA되면 **업그레이드만 담은 PR**을 따로 연다.

## lab-server와 다른 점
- lab은 Boot 4.0이라 `redisson-spring-data-40`으로 바꿔 끼운다. FDS는 4.1이라 starter 기본값(`-41`)을 그대로 쓴다 (ADR-0010).
- Exposed가 요구하는 coroutines 버전이 Boot BOM보다 높을 수 있다. 루트 빌드에서 `kotlin-coroutines.version`을 덮어쓰는 방식을 그대로 가져온다 (ADR-0006).

## 리스크 (M0 확인)
- **Pinpoint agent가 JDK 25를 지원하는가.** 홈서버 Pinpoint 버전을 확인하고, 미지원이면 (a) JDK 21로 내리거나 (b) Pinpoint를 포기하고 Micrometer Tracing으로 간다. 결정은 이 ADR을 개정해 남긴다.
  - **2026-10-16 Phase 0 결과: JDK 25를 유지한다 (잠정).** Pinpoint 3.1.1 agent를 `eclipse-temurin:25`에 붙였을 때 `JAVA_25`로 인식했고, 초기화와 AgentInfo 전송 시도까지 정상이었다.
    공식 지원 표로 확인한 것은 아니다. 실제 WebFlux/coroutine 요청이 계측되는지는 스파이크 S1에서 확정한다. S1에서 실패하면 위 (a)/(b)로 돌아간다.
  - **2026-11-07: (b)로 정리됐다.** Pinpoint를 쓰지 않고 Micrometer Tracing + OTLP(lab-server Tempo)로 간다 ([ADR-0018](0018-grafana-observability.md)). agent 호환 문제가 없어져 JDK 25는 확정이다.
