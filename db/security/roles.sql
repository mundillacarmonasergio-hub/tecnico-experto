\set ON_ERROR_STOP on
BEGIN;
DO $$
DECLARE n text; r record;
BEGIN
    FOREACH n IN ARRAY ARRAY['tecnico_ai','tecnico_etl'] LOOP
        SELECT * INTO r FROM pg_roles WHERE rolname=n;
        IF FOUND THEN
            IF shobj_description(r.oid,'pg_authid') IS DISTINCT FROM 'tecnico-experto dedicated service role'
                OR r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolreplication OR r.rolbypassrls
                OR EXISTS (SELECT 1 FROM pg_auth_members WHERE member=r.oid OR roleid=r.oid)
                OR EXISTS (SELECT 1 FROM pg_shdepend WHERE refclassid='pg_authid'::regclass
                    AND refobjid=r.oid AND deptype='o')
            THEN RAISE EXCEPTION 'Existing role % is not an isolated service role', n;
            END IF;
        ELSE
            EXECUTE format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS', n);
            EXECUTE format('COMMENT ON ROLE %I IS %L', n, 'tecnico-experto dedicated service role');
        END IF;
    END LOOP;
END $$;
SET LOCAL password_encryption = 'scram-sha-256';
ALTER ROLE tecnico_ai LOGIN PASSWORD :'ai_password' CONNECTION LIMIT 8;
ALTER ROLE tecnico_etl LOGIN PASSWORD :'etl_password' CONNECTION LIMIT 3;
ALTER ROLE tecnico_ai SET search_path TO pg_catalog, public;
ALTER ROLE tecnico_etl SET search_path TO pg_catalog, public;
ALTER ROLE tecnico_etl SET default_transaction_read_only TO on;
ALTER ROLE tecnico_ai SET statement_timeout TO '60s';
ALTER ROLE tecnico_etl SET statement_timeout TO '120s';
REVOKE ALL ON DATABASE :"db" FROM PUBLIC, tecnico_ai, tecnico_etl;
GRANT CONNECT ON DATABASE :"db" TO :"app_user", tecnico_ai, tecnico_etl;
REVOKE ALL ON SCHEMA public FROM PUBLIC, :"app_user", tecnico_ai, tecnico_etl;
GRANT USAGE ON SCHEMA public TO :"app_user", tecnico_ai, tecnico_etl;
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM PUBLIC, :"app_user", tecnico_ai, tecnico_etl;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM PUBLIC, :"app_user", tecnico_ai, tecnico_etl;
SELECT format('REVOKE ALL (%I) ON TABLE %I.%I FROM PUBLIC, %I, tecnico_ai, tecnico_etl;',
    a.attname, n.nspname, c.relname, :'app_user')
FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid
JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='public' AND c.relkind IN ('r','p','v','m','f') AND a.attnum>0
    AND NOT a.attisdropped AND a.attacl IS NOT NULL
\gexec
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM :"app_user", tecnico_ai, tecnico_etl, PUBLIC;
ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM :"app_user", tecnico_ai, tecnico_etl, PUBLIC;
GRANT SELECT, INSERT, UPDATE, DELETE ON users, refresh_tokens, machines, causes, incidents,
    incident_resolutions, messages, incident_participants, machine_downtimes, downtime_incidents TO :"app_user";
GRANT SELECT (id, uid, active) ON machines TO tecnico_ai;
GRANT SELECT, INSERT ON knowledge_documents, knowledge_document_pages,
    knowledge_document_chunks, knowledge_chunks TO tecnico_ai;
-- Required for the existing SELECT FOR UPDATE; grant on one metadata column only.
GRANT UPDATE (created_at) ON knowledge_documents TO tecnico_ai;
GRANT SELECT (id, uid, name, model, manufacturer, location, install_date, last_maintenance, active, created_at)
    ON machines TO tecnico_etl;
GRANT SELECT (id, name, category) ON causes TO tecnico_etl;
GRANT SELECT (id, machine_id, status, opened_at, closed_at) ON incidents TO tecnico_etl;
GRANT SELECT (incident_id, cause_id, repair_minutes, confirmed_at) ON incident_resolutions TO tecnico_etl;
-- The backend can append audit events, never read or change them.
GRANT INSERT ON security_audit_events TO :"app_user";
GRANT SELECT (user_id, version, encrypted_secret, last_used_step), UPDATE (last_used_step) ON admin_mfa TO :"app_user";
-- DW step 12.7: projection only, without actors or free text.
GRANT SELECT (id, machine_id, started_at, ended_at) ON machine_downtimes TO tecnico_etl;
GRANT SELECT (downtime_id, incident_id, machine_id) ON downtime_incidents TO tecnico_etl;
COMMIT;
