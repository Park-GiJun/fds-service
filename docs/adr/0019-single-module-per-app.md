# ADR-0019. 서비스와 시뮬레이션 앱은 Gradle 모듈 하나로 둔다 (domain은 패키지)

- 상태: Accepted (사용자 결정)
- 관련: ADR-0001, ADR-0013, ADR-0016, code-convention §3.1, naming §3
- Supersedes: ADR-0013의 모듈 구성(`simulation/<app>/{domain,app}`, `fds.domain`), CLAUDE.md 모노레포 구조의 `services/<svc>/{domain,app}`

## 맥락
서비스(detection · alert)와 시뮬레이션 앱(fake-pg · traffic-bot)은 `domain`(순수 Kotlin)과 `app`(Spring) 두 Gradle 모듈로 나뉘어 있었다. domain 모듈에는 `fds.domain` 빌드 검사가 붙어 Spring · Exposed · Kafka · Jackson 의존을 컴파일 단계에서 막았다.

fake-pg 승인 API를 만들면서 나눈 비용이 드러났다.
- 앱마다 `build.gradle.kts` 두 개와 testFixtures 설정이 필요하고, 파일마다 어느 모듈에 둘지 정해야 한다.
- 에러코드(`FakePgErrorCode`)가 app에 있어 domain에서 참조할 수 없다. 그래서 domain은 `require`로 두고 핸들러가 `IllegalArgumentException`을 400으로 바꾸는 우회 규칙이 생겼다. 핸들러가 변환을 빠뜨리면 500이 된다.
- detection · alert의 domain 모듈은 아직 비어 있다. 지금 옮기는 비용이 가장 작다.

lab-server는 domain을 서비스 모듈 안의 패키지로 둔다.

## 결정
- **서비스와 시뮬레이션 앱은 Gradle 모듈 하나다.** 경로는 `services/<svc>` · `simulation/<app>`, 프로젝트 경로는 `:services:detection-service` · `:simulation:fake-pg`다.
- **domain은 같은 모듈 안의 패키지 `com.gijun.fds.<svc>.domain.<aggregate>`다.** 패키지 구조(domain · application · infrastructure · shared)는 그대로다.
- **의존 방향은 Konsist 아키텍처 테스트로 강제한다.** domain 패키지는 Kotlin 표준 라이브러리 · `libs/kernel` · `libs/contracts` · 같은 앱의 `shared/domain/exception`만 import한다(Spring · Exposed · Kafka · Jackson · `libs/shared` · 같은 앱의 `application` · `infrastructure` · `shared/infrastructure` · `shared/web` 금지). application은 infrastructure를 import하지 않는다. Konsist가 들어오기 전까지는 리뷰 체크리스트 5번으로 본다.
- **`fds.domain` convention plugin은 없앤다.** 모듈 안의 패키지는 의존 검사로 가를 수 없다. 앱 모듈은 `fds.spring-service`를 쓴다.
- domain 테스트 fixture는 같은 모듈의 `src/test`에 둔다 (testFixtures 미사용).
- **domain은 요청 입력 검증 실패를 앱 예외로 직접 던진다.** 같은 앱의 `shared/domain/exception`(`<Svc>ErrorCode` · `<Svc>Exceptions.kt`)을 import해 `ValidationException`을 상속한 예외(예: `InvalidPaymentRequestException`)를 던진다. 핸들러가 `IllegalArgumentException`을 400으로 바꾸던 우회 규칙은 없앤다. 불변식 · 설정 검증은 그대로 `require` · `check`이고, 버그이므로 500이 된다.
- `libs/kernel`은 그대로 둔다. domain 패키지가 Spring 없이 예외 카테고리를 상속하는 경로다.

## 대안
- **두 모듈 유지(ADR-0013 구성)**: domain 순수성을 컴파일러가 막는다. 앱마다 빌드 파일 · testFixtures · 파일 배치 비용이 들고, domain이 에러코드를 볼 수 없어 `require` → 400 변환 규칙이 남는다. 사용자가 단순한 구조를 택했다.
- **시뮬레이션 앱만 합치기**: FDS 서비스와 시뮬레이션 앱의 구조가 달라진다. 사용자가 전부 합치기로 했다.

## 결과
- 빌드 파일이 앱마다 하나다. `Dockerfile`의 `MODULE`은 `simulation:fake-pg`처럼 앱 경로다.
- domain 순수성 위반은 컴파일이 아니라 테스트(Konsist)에서 잡힌다. Konsist(M0-02 1단계)가 들어오기 전에는 리뷰에만 기댄다.
- 서비스마다 다른 `group`(naming §3)은 유지한다. 같은 이름 프로젝트 충돌은 없어졌지만 좌표 규칙을 바꿀 이유는 없다.
