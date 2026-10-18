#!/usr/bin/env bash
# 로컬 compose 의 Postgres 초기화 (infra/compose.yaml). 볼륨이 비어 있을 때 처음 한 번만 실행된다.
# down -v 로 볼륨을 지우고 다시 up 하면 다시 실행된다.
#
# 1) infra/init-databases.sql: fds_app 롤과 fds_* database 생성 (홈서버와 같은 스크립트)
# 2) infra/db/<service>/V*.sql 을 번호 순으로 fds_app 이 적용 (표의 소유자가 fds_app 이 되게)
set -euo pipefail

psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
    -v app_password="$FDS_APP_PASSWORD" -f /fds/init-databases.sql

# 마이그레이션 디렉터리 → database (ADR-0008 DB-per-service)
declare -A DATABASE_OF=(
    [detection-service]=fds_detection
    [alert-service]=fds_alert
    [fake-pg]=fds_fakepg
)

for service in "${!DATABASE_OF[@]}"; do
    dir="/fds/db/$service"
    [[ -d "$dir" ]] || continue
    while IFS= read -r file; do
        echo "적용: $service/$(basename "$file") → ${DATABASE_OF[$service]}"
        # 초기화 중에는 unix socket 접속이 trust 라 비밀번호 없이 fds_app 으로 붙는다.
        psql -v ON_ERROR_STOP=1 -U fds_app -d "${DATABASE_OF[$service]}" -f "$file"
    done < <(find "$dir" -maxdepth 1 -name 'V*.sql' | sort -V)
done
