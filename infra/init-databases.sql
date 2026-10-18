-- FDS database 와 앱 전용 롤을 만든다. admin superuser(DB_ADMIN_USER)로 실행한다 (ADR-0008).
-- 이 인스턴스에는 postgres 롤이 없다. -U postgres 로는 동작하지 않는다.
--
--   psql -h <host> -p 5432 -U "$DB_ADMIN_USER" -d <아무 기존 database> \
--        -v app_password="$DB_PASSWORD" -f infra/init-databases.sql
--
-- 여러 번 실행해도 안전하다. 이미 있는 롤·database 는 건드리지 않는다 (비밀번호도 바꾸지 않는다).

SELECT format('CREATE ROLE fds_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'fds_app')
\gexec

SELECT format('CREATE DATABASE %I OWNER fds_app', d)
FROM unnest(ARRAY['fds_detection', 'fds_alert', 'fds_fakepg']) AS d
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = d)
\gexec

-- 공유 인스턴스라 다른 프로젝트 롤이 FDS database 에 접속하지 못하게 한다. 소유자(fds_app)는 영향이 없다.
SELECT format('REVOKE ALL ON DATABASE %I FROM PUBLIC', d)
FROM unnest(ARRAY['fds_detection', 'fds_alert', 'fds_fakepg']) AS d
\gexec
