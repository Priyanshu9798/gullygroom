-- Legacy metadata stays inaccessible until migrated and scanned.
ALTER TABLE shop_documents
    ADD COLUMN scan_state varchar(12) NOT NULL DEFAULT 'PENDING'
        CHECK (scan_state IN ('PENDING','CLEAN','INFECTED','FAILED','UNAVAILABLE')),
    ADD COLUMN document_type varchar(20) CHECK(document_type IN ('image/jpeg','image/png','application/pdf')),
    ADD COLUMN storage_provider varchar(100),
    ADD COLUMN storage_version bigint CHECK(storage_version>0),
    ADD COLUMN replaces uuid REFERENCES shop_documents(id),
    ADD COLUMN expires_at timestamptz,
    ADD CONSTRAINT managed_document_state CHECK(document_type IS NULL OR
        verification_status IN ('QUARANTINE','REVOKED','REPLACED') OR
        (scan_state='CLEAN' AND storage_version IS NOT NULL AND verification_status IN ('PENDING','APPROVED','REJECTED')));

CREATE TABLE document_verification_reviewers (
    user_id bigint PRIMARY KEY REFERENCES users(id),
    granted_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE document_verification_events (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    document_id uuid NOT NULL REFERENCES shop_documents(id),
    actor_id bigint NOT NULL REFERENCES users(id),
    action varchar(40) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);
