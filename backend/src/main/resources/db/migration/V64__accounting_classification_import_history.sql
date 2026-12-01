ALTER TABLE accounting_account_classifications
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE accounting_classification_import_batches (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    accounting_source_id UUID NOT NULL,
    file_sha256 CHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    applied_by_user_id UUID NOT NULL,
    applied_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reverted_by_user_id UUID,
    reverted_at TIMESTAMP WITH TIME ZONE,
    classified_count INTEGER NOT NULL,
    reclassified_count INTEGER NOT NULL,

    CONSTRAINT pk_accounting_classification_import_batches PRIMARY KEY (id),
    CONSTRAINT fk_acc_class_import_batch_company
        FOREIGN KEY (company_id) REFERENCES companies(id),
    CONSTRAINT fk_acc_class_import_batch_source
        FOREIGN KEY (accounting_source_id) REFERENCES accounting_sources(id),
    CONSTRAINT fk_acc_class_import_batch_applied_by
        FOREIGN KEY (applied_by_user_id) REFERENCES user_accounts(id),
    CONSTRAINT fk_acc_class_import_batch_reverted_by
        FOREIGN KEY (reverted_by_user_id) REFERENCES user_accounts(id),
    CONSTRAINT ck_acc_class_import_batch_hash
        CHECK (file_sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_acc_class_import_batch_status
        CHECK (status IN ('APPLIED', 'REVERTED')),
    CONSTRAINT ck_acc_class_import_batch_counts
        CHECK (classified_count >= 0 AND reclassified_count >= 0),
    CONSTRAINT ck_acc_class_import_batch_reverted
        CHECK (
            (status = 'APPLIED' AND reverted_by_user_id IS NULL AND reverted_at IS NULL)
            OR
            (status = 'REVERTED' AND reverted_by_user_id IS NOT NULL AND reverted_at IS NOT NULL)
        )
);

CREATE INDEX idx_acc_class_import_batches_company_applied
    ON accounting_classification_import_batches (company_id, applied_at DESC, id DESC);

CREATE TABLE accounting_classification_import_changes (
    id UUID NOT NULL,
    batch_id UUID NOT NULL,
    accounting_account_id UUID NOT NULL,
    previous_dre_classification_id UUID,
    applied_dre_classification_id UUID NOT NULL,
    applied_account_classification_id UUID NOT NULL,
    applied_classification_version BIGINT NOT NULL,
    action VARCHAR(20) NOT NULL,

    CONSTRAINT pk_accounting_classification_import_changes PRIMARY KEY (id),
    CONSTRAINT fk_acc_class_import_change_batch
        FOREIGN KEY (batch_id)
        REFERENCES accounting_classification_import_batches(id)
        ON DELETE CASCADE,
    CONSTRAINT fk_acc_class_import_change_account
        FOREIGN KEY (accounting_account_id)
        REFERENCES accounting_accounts(id),
    CONSTRAINT fk_acc_class_import_change_previous_dre
        FOREIGN KEY (previous_dre_classification_id)
        REFERENCES dre_classifications(id),
    CONSTRAINT fk_acc_class_import_change_applied_dre
        FOREIGN KEY (applied_dre_classification_id)
        REFERENCES dre_classifications(id),
    CONSTRAINT ck_acc_class_import_change_version
        CHECK (applied_classification_version >= 0),
    CONSTRAINT uk_acc_class_import_change_batch_account
        UNIQUE (batch_id, accounting_account_id),
    CONSTRAINT ck_acc_class_import_change_action
        CHECK (action IN ('CLASSIFIED', 'RECLASSIFIED')),
    CONSTRAINT ck_acc_class_import_change_previous
        CHECK (
            (action = 'CLASSIFIED' AND previous_dre_classification_id IS NULL)
            OR
            (action = 'RECLASSIFIED' AND previous_dre_classification_id IS NOT NULL)
        )
);

CREATE INDEX idx_acc_class_import_changes_batch
    ON accounting_classification_import_changes (batch_id, id);
