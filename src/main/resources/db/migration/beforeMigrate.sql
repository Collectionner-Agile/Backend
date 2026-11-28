-- Flyway runs this before every migration run. Migration V5 takes privileges away from roles that
-- every Supabase database has; any other PostgreSQL (Railway, docker-compose) needs them to exist
-- first. Where they already exist, nothing happens and no extra permission is needed.
-- They cannot log in and are given nothing.
DO $$
DECLARE
    wanted text;
BEGIN
    FOREACH wanted IN ARRAY ARRAY['postgres', 'anon', 'authenticated']
    LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = wanted) THEN
            EXECUTE format('CREATE ROLE %I NOLOGIN', wanted);
        END IF;
    END LOOP;
END
$$;
