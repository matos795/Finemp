package com.finemp.accounting.sync.execution;

import com.finemp.accounting.sync.SyncFailureCode;
import java.util.Optional;
import java.util.UUID;

public interface SyncExecutionLifecycle {
    Optional<ClaimedSyncRun> claim(UUID runId);
    Optional<ClaimedSyncRun> claimConnector(UUID runId, SyncClaimAgent agent);
    SyncFailureDisposition failIfCurrent(ClaimedSyncRun claim, SyncFailureCode code);
    default SyncFailureDisposition failIfCurrent(
            ClaimedSyncRun claim,
            SyncFailureCode code,
            AccountingConflictDiagnosticCode diagnosticCode) {
        return failIfCurrent(claim, code);
    }
    boolean renewLease(ClaimedSyncRun claim);
}

