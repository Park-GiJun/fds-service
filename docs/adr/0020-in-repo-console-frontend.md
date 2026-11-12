# ADR-0020. 콘솔 프론트엔드를 이 저장소에 둔다 (Kotlin/JS + Compose HTML)

- 상태: Accepted (사용자 결정)
- 관련: ADR-0008, ADR-0013, ADR-0014, SIM001 §5.2 · §5.4, overview §3 · §4
- Supersedes: "봇 제어 화면은 `lab-server/frontend`에서 개발한다. 이 저장소에는 프론트를 두지 않는다" (CLAUDE.md, SIM001 §5.4)

## 맥락
봇 제어 화면은 `lab-server`의 FDS 탭(`FdsPage.kt`)과 dashboard 중계(`/dash-api/fds/**`)로 만들기로 했었다. 그러면 화면 하나를 고칠 때마다 두 저장소를 같이 고치고 배포해야 하고, 제어 API의 필드 이름이 저쪽 코드에 묶인다. 운영자 화면(알림 케이스 · 피드백, M3 · M5)도 곧 필요한데 그것까지 `lab-server`에 두면 FDS의 화면이 FDS 밖에서 자란다.

## 결정
- **콘솔 프론트엔드는 이 저장소의 `frontend/`에 둔다.** 봇 제어 화면에서 시작하고, 탐지 · 알림 · 품질 화면도 같은 콘솔의 메뉴로 넣는다.
- **Kotlin/JS + Compose HTML이다.** `lab-server/frontend`와 같은 조합(Kotlin 2.3 multiplatform, `js { browser }`, Compose HTML, kotlinx-serialization)이라 기존 화면 코드를 옮기기 쉽다.
- **별도 Gradle 빌드다.** 루트 `settings.gradle.kts`에 넣지 않고 `frontend/`에 자기 wrapper를 둔다. JVM 서비스의 convention plugin · ktlint(spotless) · Konsist는 적용하지 않는다. 소스에 주석을 쓰지 않는 규칙과 네이밍은 그대로 따른다.
- **패키지 루트는 `com.gijun.fds.console`, 산출물 이름은 `fds-console`, 개발 서버 포트는 19330이다.**
- **화면은 같은 출처의 경로만 부른다.** 브라우저는 `/api/sim/**`를 부르고, 개발 서버(webpack proxy)와 nginx가 그것을 traffic-bot으로 넘긴다. 봇에 CORS를 열지 않는다.
- **콘솔은 `https://fds.gijun.net`으로 공개한다.** 다른 `*.gijun.net` 사이트와 같은 방식이다: 호스트 nginx가 와일드카드 인증서로 TLS를 끝내고 `127.0.0.1:19330`의 콘솔 컨테이너로 통째로 넘긴다. 호스트 nginx 설정의 정본은 `deploy/nginx/fds.gijun.net.conf`이고 사람이 적용한다. 봇 포트는 호스트에 열지 않는다. 콘솔 nginx가 `/api/sim/`에 요청 수 상한(IP당 5r/s)을 건다. 인증은 SIM001 §5.2에서 정한다.
- 화면은 상태를 갖지 않고, Kafka · fake-pg · DB에 직접 붙지 않으며, 규칙(409 등)을 따로 판단하지 않는다. 화면이 하는 일은 전부 curl로도 할 수 있어야 한다.
- 화면은 `frontend/src/jsMain/resources/styles.css`의 토큰과 `ui/` 컴포넌트로만 만든다. 목록은 콘솔의 `/system/design` 화면이 보여 준다.

## 대안
- **`lab-server` FDS 탭 유지**: 로그인 · 배포가 이미 있다. 두 저장소를 같이 고쳐야 하고 FDS 화면이 FDS 밖에 있다. 사용자가 기각했다.
- **Compose Multiplatform(Wasm)**: 캔버스에 그려 번들이 크고, 폼 · 표 위주의 운영 화면에서 얻는 것이 없다. HTML 요소를 그대로 쓰는 쪽이 디버깅과 접근성에 낫다.
- **봇이 정적 파일을 서빙**: 컨테이너가 늘지 않는다. 운영자 화면은 gateway 뒤의 API를 부르므로 출처가 달라져 맞지 않는다.
- **루트 Gradle 빌드에 모듈로 넣기**: 빌드가 하나다. JVM 전용 convention plugin과 섞이고 Kotlin/JS 툴체인(node · yarn)이 모든 빌드에 끼어든다.

## 결과
- 화면과 제어 API를 한 저장소 · 한 PR에서 고친다. `lab-server`의 FDS 탭과 dashboard 중계는 쓰지 않는다(지우는 일은 `lab-server` 작업이다).
- 컨테이너(nginx)가 하나 는다. JVM이 아니라 메모리 예산(ADR-0008)에 주는 영향은 작다. `mem_limit`은 배포에 등록할 때 정한다.
- 로그인이 없다. 공개 주소에서 누구나 `/api/sim/**`를 부를 수 있다. 지금은 연결 확인(echo · carry)뿐이라 요청 수 상한으로 막는다. 실행 제어 API를 붙이기 전에 인증을 정한다(SIM001 §5.2).
- 운영자 화면이 gateway(19302) 뒤의 API를 부르게 되면 nginx에 그 경로의 proxy를 더한다(ADR-0014의 고정 URL).
- 프론트는 ktlint · Konsist 밖이다. 스타일은 리뷰로 본다.
