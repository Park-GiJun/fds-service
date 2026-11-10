# FDS (Fraud Detection System) 문서

| 문서 | 내용 | 상태 |
|---|---|---|
| [architecture/overview.md](architecture/overview.md) | 시스템 전체 구조, 서비스 경계, 기술 스택, 공통 규약 | Draft |
| [design/F001-amount-anomaly-detection.md](design/F001-amount-anomaly-detection.md) | 첫 기능: 평소 대비 이상 금액 탐지 및 알림 | Draft |
| [conventions/naming-convention.md](conventions/naming-convention.md) | 네이밍 컨벤션 + 도메인 용어집 (코드 · DB · 토픽 · Redis · API · 설정 · 지표) | Accepted |
| [conventions/code-convention.md](conventions/code-convention.md) | 코드 컨벤션: 포매팅, 레이어 규칙, 코루틴, 예외, 로깅, 테스트 | Accepted |
| [design/SIM001-traffic-simulation.md](design/SIM001-traffic-simulation.md) | 트래픽 시뮬레이션: 가상 시계·콜드스타트(따라잡기), 페르소나·시나리오·제어 API, fake-pg | Draft |
| [plan/M0-bootstrap.md](plan/M0-bootstrap.md) | M0 목표 · DoD · 스파이크 결과 · 단계 순서. 할 일은 [plan/M0/](plan/M0/) 단계 파일 | Ready |
| [adr/](adr/) | 아키텍처 결정 기록 (ADR) | - |

## 역할 분담

- **코드 작성**: 사용자
- **Claude**: 설계 보조, 문서화, 코드 리뷰, 커밋 히스토리 관리

## 문서 규칙

- 설계가 바뀌면 코드보다 문서를 **먼저** 고친다. 문서와 코드가 다르면 문서 쪽을 버그로 본다.
- 설계 문서는 완성형(정해진 최종 모습)만 담는다. 진행 상황은 `plan/M<n>/` 단계 파일에만 적는다.
- 되돌리기 어려운 결정(스택, 경계, 데이터 소유권, 메시지 계약)은 반드시 ADR로 남긴다.
- ADR 상태: `Proposed` → `Accepted` → (`Superseded by ADR-xxxx` | `Deprecated`)
- 기능 설계 문서는 `design/F{번호}-{slug}.md` 형식을 쓴다.
