package com.finemp.accounting.sync.execution;

import com.finemp.accounting.sync.SyncFailureCode;
import java.util.Objects;

public class SyncPublicationRejectedException extends RuntimeException {
    private final SyncFailureCode code;
    private final AccountingConflictDiagnosticCode diagnosticCode;

    public SyncPublicationRejectedException(SyncFailureCode code) {
        this(code, null);
    }

    public SyncPublicationRejectedException(
            SyncFailureCode code,
            AccountingConflictDiagnosticCode diagnosticCode) {
        super("Accounting publication rejected without changing previously published data.");
        this.code = Objects.requireNonNull(code);
        if (diagnosticCode != null && code != SyncFailureCode.DATA_CONFLICT) {
            throw new IllegalArgumentException("Conflict diagnostics require DATA_CONFLICT.");
        }
        this.diagnosticCode = diagnosticCode;
    }

    public SyncFailureCode getCode() {
        return code;
    }

    public AccountingConflictDiagnosticCode getDiagnosticCode() {
        return diagnosticCode;
    }
}
