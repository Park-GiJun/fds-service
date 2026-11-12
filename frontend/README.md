# fds-console

FDS 콘솔 프론트엔드다 (Kotlin/JS + Compose HTML, ADR-0020). 루트 Gradle 빌드와 따로 돈다.

| 할 일 | 명령 (`frontend/`에서) |
|---|---|
| 개발 서버 (19330, `/api/sim` → traffic-bot) | `./gradlew jsBrowserDevelopmentRun --continuous` |
| 다른 주소의 봇에 붙기 | `TRAFFIC_BOT_URL=http://localhost:19322 ./gradlew jsBrowserDevelopmentRun` |
| 테스트 | `./gradlew jsNodeTest` |
| 배포용 번들 | `./gradlew jsBrowserDistribution` → `build/dist/js/productionExecutable` |

- 화면은 `src/jsMain/resources/styles.css`의 토큰과 `ui/` 컴포넌트로만 만든다. 목록은 `/system/design` 화면에 있다.
- 메뉴는 `src/commonMain/.../nav/Menu.kt` 한 곳에서 정한다. API가 없는 화면은 `MenuStatus.PLANNED`로 둔다.
- 화면은 같은 출처의 `/api/sim/**`만 부른다. 봇에 CORS를 열지 않는다 (SIM001 §5.4).
- 배포는 `deploy/docker-compose.yml`의 `console`이고 공개 주소는 `https://fds.gijun.net`이다. 호스트 nginx 설정의 정본은 `deploy/nginx/fds.gijun.net.conf`다 (SIM001 §5.2).
