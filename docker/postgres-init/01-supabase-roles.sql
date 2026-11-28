-- For the local database of docker-compose only. Migration V5 takes privileges away from roles
-- that every Supabase database already has; a plain PostgreSQL needs them to exist.
-- PostgreSQL runs this once, when it creates a new data volume.
CREATE ROLE postgres NOLOGIN;
CREATE ROLE anon NOLOGIN;
CREATE ROLE authenticated NOLOGIN;
