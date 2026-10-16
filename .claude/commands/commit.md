---
description: 모듈별로 나눠 커밋하고 history/YYYYMMDD/ 에 커밋 단위 작업 히스토리를 기록한다 (원격이 있으면 push)
argument-hint: [커밋 메시지 힌트 (선택)]
allowed-tools: Bash, Read, Write, Edit, Glob, Grep, Agent
---

# /commit — 모듈별 분리 커밋 + 작업 히스토리 기록 (+ push)

현재 작업 트리의 변경사항을 **모듈 단위로 나눠 각각 커밋**하고, 커밋마다 저장소 루트
`history/YYYYMMDD/` 에 작업 히스토리 문서를 하나씩 남긴다. 원격(`git remote`)이 있으면 마지막에
**`git push` 한 번**으로 반영한다. **히스토리 문서 작성은 반드시 Sonnet 모델 서브에이전트에게 위임한다**
(본 세션 모델이 직접 쓰지 않는다).

## 입력

- `$ARGUMENTS`: 커밋 메시지 힌트(선택). 있으면 커밋 메시지·히스토리 제목에 반영한다.

## 커밋 메시지 형식 (필수)

```
<type>[<scope>] : <한 줄 요약>
```

- `type`: `feat` / `fix` / `refactor` / `docs` / `chore` / `test` / `ci` 중 변경 성격에 맞는 것.
- `scope`: 커밋 그룹의 모듈명. 예: `detection-service`, `alert-service`, `fake-pg`, `traffic-bot`,
  `api-gateway`, `contracts`, `shared`. 모듈이 아닌 그룹은 `config-repo` / `infra` / `deploy` /
  `build` / `docs` / `claude` 등 디렉터리 성격에 맞는 이름.
- 예: `feat[detection-service] : R-AMT-001 MaxRatio 룰과 프로필 snapshot 조회 포트 추가`
- **`Co-Authored-By` 줄을 붙이지 않는다.** 커밋 메시지는 위 제목 한 줄로 끝낸다
  (Claude 를 공동 작성자로 적는 줄, "Generated with" 류의 꼬리말 모두 쓰지 않는다).

## 절차 (순서대로)

### 1. 변경사항 파악
- `git status --porcelain` 과 `git diff HEAD` (스테이징 여부 무관하게 전체)를 확인한다.
  첫 커밋 전이라 `HEAD` 가 없으면 `git status` 와 `git diff --cached` 로 대신한다.
- 변경이 하나도 없으면 **중단**하고 사용자에게 알린다.
- `.env`·자격증명·webhook URL 등 시크릿으로 보이는 파일이나 값이 있으면 **진행 전 중단**하고 사용자에게 확인.
- 최근 커밋 스타일 참고를 위해 `git log --oneline -5` 를 본다.

### 2. 모듈별 커밋 그룹 나누기
변경 파일을 아래 규칙으로 그룹핑한다. **그룹 1개 = 커밋 1개 = 히스토리 문서 1개.**

| 경로 | scope |
|---|---|
| `services/<svc>/**` (domain + app 모듈 함께) | `<svc>` |
| `simulation/<app>/**` | `<app>` (`fake-pg`, `traffic-bot`) |
| `platform/<app>/**` | `<app>` (`config-server`, `discovery-server`, `api-gateway`) |
| `libs/<lib>/**` | `<lib>` (`contracts`, `shared`) |
| `config-repo/<svc>.yml` | 해당 모듈 그룹에 **합류**. 설정만 바뀌었으면 `config-repo` |
| `infra/db/<svc>/**` | 해당 모듈 그룹에 **합류**. 마이그레이션만이면 `infra` |
| 루트 `settings.gradle.kts`·`build.gradle.kts`·`gradle/**`·`build-logic/**` | 특정 모듈 신설/변경에 딸린 것이면 합류, 아니면 `build` |
| `infra/**` 나머지 | `infra` |
| `deploy/**` | `deploy` |
| `docs/**`, 루트 `README.md`·`CLAUDE.md` | `docs` |
| `.claude/**` | `claude` |
| `.gitignore`·`.gitattributes` 등 루트 설정 | `chore` 성격이면 scope `repo` |

- 논리적으로 한 작업인데 위 규칙이 억지로 쪼개는 경우(예: 새 서비스 스캐폴드 = 모듈 + config-repo +
  gateway 라우트 + settings + infra/db)는 **한 그룹으로 묶는 게 우선**이다. 그룹핑의 목적은
  "커밋 하나 = 의미 있는 작업 단위 하나"이지 기계적인 디렉터리 분할이 아니다.
- **이벤트 계약 변경은 `contracts` 커밋을 먼저** 둔다. 그 계약을 쓰는 서비스 커밋이 뒤따른다.
- 그룹 순서: 의존받는 쪽 먼저 (shared → contracts → 서비스들 → config/infra/deploy/docs 순).

### 3. 히스토리 경로·시퀀스 결정
- 오늘 날짜: `Get-Date -Format yyyyMMdd` (예: `20261016`).
- 디렉터리: `history/<YYYYMMDD>/` (없으면 생성).
- Glob(`history/<YYYYMMDD>/*.md`)으로 기존 최대 시퀀스를 찾아, 그룹들에 순서대로
  `<YYYYMMDD>-<NN>.md`(`NN`=`01`~`99`, zero-pad) 번호를 배정한다. `99` 초과 시 중단.

### 4. 히스토리 문서 작성 — **Sonnet 서브에이전트**
Agent 툴 호출 (**반드시 `model: "sonnet"`, `run_in_background: false`**). 그룹이 여러 개면
**한 번의 호출로 모든 그룹의 문서를 한꺼번에** 쓰게 한다(호출 남발 금지).

- 프롬프트에 담을 것: 그룹별 파일 목록과 diff(길면 `--stat` + 핵심 발췌), 그룹별 커밋 메시지
  (2단계에서 정한 것), 사용자 힌트(`$ARGUMENTS`), 이번 세션 작업 요약, 관련 설계 문서·ADR 경로,
  그룹별 대상 파일 경로.
- **파일 내용만 정확히 쓰고 다른 작업은 하지 말 것**을 명시한다.
- 각 문서는 아래 템플릿의 **한국어** 마크다운:

```markdown
# <작업 한 줄 요약>

- **일시**: YYYY-MM-DD HH:mm
- **커밋**: <커밋 메시지 제목 한 줄 — 해시는 적지 않는다(커밋이 자기 해시를 담을 수 없음)>
- **관련 문서**: <docs/design/F00x-… · docs/adr/00xx-… — 없으면 "없음">

## 작업 내용
<무엇을 왜 했는지 2~5문장>

## 변경 파일
<파일 경로 목록 + 각 파일에서 바뀐 것 한 줄>

## 주요 결정사항
<설계/구현 판단이 있었다면. ADR 로 남길 만한 결정이면 그렇다고 적는다. 없으면 "없음">

## 후속 작업
<남은 일이 있다면. 없으면 "없음">
```

- 서브에이전트가 끝나면 모든 문서가 실제로 생성됐는지, 끝에 엉뚱한 텍스트(태그 잔여물 등)가
  섞이지 않았는지 확인하고 필요하면 정리한다.

### 5. 그룹별 커밋 → (원격이 있으면) push
그룹 순서대로 반복한다:
1. 그 그룹의 파일들 + 해당 히스토리 문서만 `git add <경로들>` 로 스테이징한다
   (**`git add -A` 금지** — 다른 그룹 파일이 섞인다).
2. 위 형식의 메시지로 커밋한다.

모든 그룹 커밋 후 남은 변경이 없는지 `git status --porcelain` 으로 확인한다(누락분이 있으면
적절한 그룹으로 추가 커밋). 그다음:
- `git remote` 가 비어 있으면 push 하지 않고 "원격 없음 — 로컬 커밋만" 이라고 보고한다.
- 원격이 있으면 **`git push`** 한다. push 가 실패하면(rejected 등) 임의로 force push 하지 말고 사용자에게 보고한다.

### 6. 보고
- 커밋별 `해시 · 메시지 · 히스토리 파일 경로` 목록과 push 결과를 사용자에게 알린다.

## 규칙

- 히스토리 문서는 항상 Sonnet 서브에이전트가 쓴다. 비용을 줄이려는 것이므로 직접 쓰지 말 것.
- `history/` 는 git 추적 대상이다(.gitignore 에 넣지 않는다).
- 같은 날 커밋이 쌓이면 `-01`, `-02`, … 로 이어진다.
- push 는 `git push` 만 한다. force push·브랜치 변경은 하지 않는다.
- 코드는 사용자가 쓴다. 이 커맨드는 **커밋을 나누고 기록만** 하며, 커밋을 위해 코드를 고치지 않는다.
  커밋 중에 버그나 컨벤션 위반을 발견하면 커밋을 멈추고 리뷰 코멘트로 보고한다.
