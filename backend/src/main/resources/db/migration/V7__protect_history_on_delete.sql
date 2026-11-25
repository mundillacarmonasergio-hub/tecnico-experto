-- Conservar documentación vectorial y resoluciones confirmadas.
ALTER TABLE knowledge_chunks
    DROP CONSTRAINT knowledge_chunks_machine_id_fkey,
    ADD CONSTRAINT knowledge_chunks_machine_id_fkey
        FOREIGN KEY (machine_id) REFERENCES machines(id) ON DELETE RESTRICT;
ALTER TABLE incident_resolutions
    DROP CONSTRAINT incident_resolutions_incident_id_fkey,
    ADD CONSTRAINT incident_resolutions_incident_id_fkey
        FOREIGN KEY (incident_id) REFERENCES incidents(id) ON DELETE RESTRICT;
