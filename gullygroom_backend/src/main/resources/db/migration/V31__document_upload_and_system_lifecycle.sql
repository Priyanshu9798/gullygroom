ALTER TABLE shop_documents
    ADD COLUMN upload_state varchar(12) NOT NULL DEFAULT 'UNCERTAIN'
        CHECK (upload_state IN ('ACTIVE','CONFIRMED','UNCERTAIN','ABANDONED')),
    ADD COLUMN upload_claim uuid,
    ADD COLUMN upload_deadline timestamptz,
    ADD COLUMN upload_attempts integer NOT NULL DEFAULT 0 CHECK (upload_attempts>=0),
    ADD COLUMN uncertain_since timestamptz;

UPDATE shop_documents SET upload_state='CONFIRMED' WHERE storage_version IS NOT NULL;

ALTER TABLE document_verification_events
    ALTER COLUMN actor_id DROP NOT NULL,
    ADD COLUMN system_event boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT document_event_actor_integrity CHECK
        ((system_event AND actor_id IS NULL) OR (NOT system_event AND actor_id IS NOT NULL));

CREATE UNIQUE INDEX document_system_transition_once
    ON document_verification_events(document_id,action) WHERE system_event;
