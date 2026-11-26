\set ON_ERROR_STOP on
SELECT set_config('tecnico.verify_app', :'app_user', false);
DO $$
DECLARE a text := current_setting('tecnico.verify_app');
BEGIN
    IF has_any_column_privilege('tecnico_ai','public.users','SELECT')
        OR has_any_column_privilege('tecnico_ai','public.refresh_tokens','SELECT')
        OR has_any_column_privilege('tecnico_ai','public.messages','SELECT')
        OR has_any_column_privilege('tecnico_ai','public.machines','UPDATE')
        OR has_table_privilege('tecnico_ai','public.knowledge_documents','DELETE')
        OR has_column_privilege('tecnico_ai','public.knowledge_documents','filename','UPDATE')
        OR NOT has_column_privilege('tecnico_ai','public.knowledge_documents','created_at','UPDATE')
        OR NOT has_table_privilege('tecnico_ai','public.knowledge_chunks','INSERT')
        OR NOT has_column_privilege('tecnico_ai','public.machines','uid','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.users','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.refresh_tokens','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.messages','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.knowledge_documents','SELECT')
        OR has_column_privilege('tecnico_etl','public.incidents','symptom_text','SELECT')
        OR has_column_privilege('tecnico_etl','public.incidents','reported_by','SELECT')
        OR has_column_privilege('tecnico_etl','public.incident_resolutions','solution','SELECT')
        OR NOT has_column_privilege('tecnico_etl','public.incidents','status','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.incidents','UPDATE')
        OR has_table_privilege('tecnico_etl','public.incidents','INSERT,DELETE,TRUNCATE')
        OR has_any_column_privilege(a,'public.flyway_schema_history','SELECT,UPDATE,INSERT')
        OR has_table_privilege(a,'public.flyway_schema_history','DELETE,TRUNCATE')
        OR has_any_column_privilege(a,'public.knowledge_documents','SELECT,UPDATE,INSERT')
        OR NOT has_table_privilege(a,'public.users','SELECT')
        OR NOT has_table_privilege(a,'public.machine_downtimes','INSERT')
        OR has_schema_privilege(a,'public','CREATE')
        OR has_schema_privilege('tecnico_ai','public','CREATE')
        OR has_schema_privilege('tecnico_etl','public','CREATE')
        OR NOT has_table_privilege(a,'public.security_audit_events','INSERT')
        OR has_any_column_privilege(a,'public.security_audit_events','SELECT,UPDATE')
        OR has_table_privilege(a,'public.security_audit_events','DELETE,TRUNCATE')
        OR has_any_column_privilege('tecnico_ai','public.security_audit_events','SELECT,INSERT,UPDATE')
        OR has_any_column_privilege('tecnico_etl','public.security_audit_events','SELECT,INSERT,UPDATE')
        OR has_any_column_privilege('tecnico_ai','public.admin_mfa','SELECT,INSERT,UPDATE')
        OR has_any_column_privilege('tecnico_etl','public.admin_mfa','SELECT,INSERT,UPDATE')
        OR has_column_privilege(a,'public.admin_mfa','encrypted_secret','UPDATE')
        OR has_table_privilege(a,'public.admin_mfa','INSERT,DELETE,TRUNCATE')
        OR NOT has_column_privilege(a,'public.admin_mfa','last_used_step','UPDATE')
        OR NOT has_column_privilege('tecnico_etl','public.machine_downtimes','started_at','SELECT')
        OR NOT has_column_privilege('tecnico_etl','public.downtime_incidents','incident_id','SELECT')
        OR has_column_privilege('tecnico_etl','public.machine_downtimes','started_by','SELECT')
        OR has_column_privilege('tecnico_etl','public.machine_downtimes','end_note','SELECT')
        OR has_column_privilege('tecnico_etl','public.downtime_incidents','linked_by','SELECT')
        OR has_any_column_privilege('tecnico_etl','public.machine_downtimes','UPDATE')
        OR has_table_privilege('tecnico_etl','public.machine_downtimes','INSERT,DELETE,TRUNCATE')
    THEN RAISE EXCEPTION 'Service privilege check failed'; END IF;
END $$;
SET ROLE tecnico_ai;
SELECT id FROM public.machines WHERE active=true LIMIT 0;
SELECT id FROM public.knowledge_documents LIMIT 0 FOR UPDATE;
SELECT id FROM public.knowledge_chunks LIMIT 0;
RESET ROLE;
SET ROLE tecnico_etl;
SELECT id, uid, name, model, manufacturer, location, install_date, last_maintenance, active, created_at FROM public.machines LIMIT 0;
SELECT id, name, category FROM public.causes LIMIT 0;
SELECT id,machine_id,status,opened_at,closed_at FROM public.incidents LIMIT 0;
SELECT incident_id,cause_id,repair_minutes,confirmed_at FROM public.incident_resolutions LIMIT 0;
SELECT id,machine_id,started_at,ended_at FROM public.machine_downtimes LIMIT 0;
SELECT downtime_id,incident_id,machine_id FROM public.downtime_incidents LIMIT 0;
RESET ROLE;
