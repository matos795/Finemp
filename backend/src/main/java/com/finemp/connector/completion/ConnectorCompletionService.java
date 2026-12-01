package com.finemp.connector.completion;

import com.finemp.accounting.sync.*;
import com.finemp.accounting.sync.execution.*;
import com.finemp.accounting.sync.publication.AccountingPublicationTransaction;
import com.finemp.connector.ConnectorIdentity;
import com.finemp.connector.work.ConnectorWorkNotCurrentException;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@ConditionalOnProperty(prefix = "finemp.connector.protocol", name = "enabled", havingValue = "true")
public class ConnectorCompletionService {
    private static final System.Logger LOGGER =
            System.getLogger(ConnectorCompletionService.class.getName());

    private final ConnectorCompletionContext context;
    private final ConnectorBatchDecoder decoder;
    private final ConnectorCanonicalV2Decoder v2Decoder;
    private final AccountingPublicationTransaction publication;
    private final SyncExecutionLifecycle lifecycle;
    public ConnectorCompletionService(
            ConnectorCompletionContext context,
            ConnectorBatchDecoder decoder,
            ConnectorCanonicalV2Decoder v2Decoder,
            AccountingPublicationTransaction publication,
            SyncExecutionLifecycle lifecycle) {
        this.context = context;
        this.decoder = decoder;
        this.v2Decoder = v2Decoder;
        this.publication = publication;
        this.lifecycle = lifecycle;
    }
    @Transactional(propagation = Propagation.NEVER)
    public ConnectorCompletionOutcome complete(ConnectorIdentity identity, UUID attemptId, InputStream input) {
        var claim = context.currentClaim(identity, attemptId);
        var batch = decoder.decode(input); // No PostgreSQL transaction or lock is held during parsing.
        try { publication.publishConnector(claim, batch.observedIdentity(), batch.movements()); }
        catch (StaleSyncClaimException stale) { throw new ConnectorWorkNotCurrentException(); }
        catch (SyncPublicationRejectedException rejected) {
            logConflictDiagnostic(rejected);
            return failed(identity, attemptId, claim, rejected.getCode(), rejected.getDiagnosticCode());
        }
        catch (RuntimeException unavailable) { return failed(identity, attemptId, claim, SyncFailureCode.PUBLICATION_FAILED); }
        return new ConnectorCompletionOutcome(200, context.result(identity, attemptId));
    }
    @Transactional(propagation = Propagation.NEVER)
    public ConnectorCompletionOutcome completeV2(ConnectorIdentity identity, UUID attemptId, InputStream input) {
        var claim = context.currentClaim(identity, attemptId);
        var batch = v2Decoder.decode(input);
        try { publication.publishConnectorV2(claim, batch); }
        catch (StaleSyncClaimException stale) { throw new ConnectorWorkNotCurrentException(); }
        catch (SyncPublicationRejectedException rejected) {
            logConflictDiagnostic(rejected);
            return failed(identity, attemptId, claim, rejected.getCode(), rejected.getDiagnosticCode());
        }
        catch (RuntimeException unavailable) { return failed(identity, attemptId, claim, SyncFailureCode.PUBLICATION_FAILED); }
        return new ConnectorCompletionOutcome(200, context.result(identity, attemptId));
    }

    private void logConflictDiagnostic(SyncPublicationRejectedException rejected) {
        if (rejected.getDiagnosticCode() == null) {
            return;
        }
        LOGGER.log(
                System.Logger.Level.WARNING,
                "FINEMP accounting publication conflict diagnostic={0}",
                rejected.getDiagnosticCode().name());
    }

    @Transactional(propagation = Propagation.NEVER)
    public ConnectorCompletionOutcome reportFailure(ConnectorIdentity identity, UUID attemptId, InputStream input) {
        var claim = context.currentClaim(identity, attemptId);
        return failed(identity, attemptId, claim, decoder.decodeFailure(input));
    }
    private ConnectorCompletionOutcome failed(ConnectorIdentity identity, UUID attemptId, ClaimedSyncRun claim, SyncFailureCode code) {
        return failed(identity, attemptId, claim, code, null);
    }
    private ConnectorCompletionOutcome failed(
            ConnectorIdentity identity,
            UUID attemptId,
            ClaimedSyncRun claim,
            SyncFailureCode code,
            AccountingConflictDiagnosticCode diagnosticCode) {
        var disposition = diagnosticCode == null
                ? lifecycle.failIfCurrent(claim, code)
                : lifecycle.failIfCurrent(claim, code, diagnosticCode); // A separate transaction after the publication rolled back.
        if (disposition == SyncFailureDisposition.STALE) throw new ConnectorWorkNotCurrentException();
        return new ConnectorCompletionOutcome(disposition == SyncFailureDisposition.RETRY_SCHEDULED ? 202 : 422, context.result(identity, attemptId));
    }
}
