ALTER TABLE shop_documents
    ADD COLUMN purge_state varchar(12) NOT NULL DEFAULT 'NONE'
        CHECK (purge_state IN ('NONE','PENDING','DELETED')),
    ADD COLUMN purge_attempts integer NOT NULL DEFAULT 0 CHECK (purge_attempts>=0),
    ADD COLUMN purge_after timestamptz;

CREATE INDEX shop_documents_pending_purge
    ON shop_documents(purge_after) WHERE purge_state='PENDING';
