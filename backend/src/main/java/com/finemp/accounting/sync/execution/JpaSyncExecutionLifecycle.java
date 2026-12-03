package com.finemp.accounting.sync.execution;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.accounting.reading.AccountingReadRequest;
import com.finemp.accounting.source.*;
import com.finemp.accounting.sync.*;
import com.finemp.accounting.sync.control.SyncControlTransactionGuard;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnExpression("${finemp.sync.executor.enabled:false} || ${finemp.connector.protocol.enabled:false}")
public class JpaSyncExecutionLifecycle implements SyncExecutionLifecycle {
    private final SyncRunRepository runs;
    private final AccountingSourceRepository sources;
    private final SyncRunEventRepository events;
    private final CompanyPermissionAuthorizationService permissions;
    private final SyncControlTransactionGuard transactions;
    private final Clock clock;
    private final SyncAttemptRepository attempts;
    private final SyncRetryPolicy retry;
    private final ObjectProvider<SyncAgentAuthorization> agents;
    public JpaSyncExecutionLifecycle(SyncRunRepository runs, AccountingSourceRepository sources, SyncRunEventRepository events,
            CompanyPermissionAuthorizationService permissions, SyncControlTransactionGuard transactions, Clock clock,
            SyncAttemptRepository attempts, SyncRetryPolicy retry, ObjectProvider<SyncAgentAuthorization> agents) {
        this.runs = runs; this.sources = sources; this.events = events; this.permissions = permissions;
        this.transactions = transactions; this.clock = clock; this.attempts = attempts; this.retry = retry;
        this.agents = agents;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<ClaimedSyncRun> claim(UUID runId) {
        return claimInternal(runId, SyncClaimAgent.direct());
    }
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<ClaimedSyncRun> claimConnector(UUID runId, SyncClaimAgent agent) {
        if (agent == null || !agent.isConnector()) return Optional.empty();
        return claimInternal(runId, agent);
    }
    private Optional<ClaimedSyncRun> claimInternal(UUID runId, SyncClaimAgent agent) {
        transactions.requireReadCommitted();
        var locked = lock(runId, null);
        if (locked.isEmpty()) return Optional.empty();
        var run = locked.get().run(); var source = locked.get().source(); Instant now = clock.instant();
        if (!agentIsCurrent(agent, source)) return Optional.empty();
        if (run.getStatus() == SyncRunStatus.REQUESTED) {
            run.start(now);
            events.save(new SyncRunEvent(run, SyncRunActorType.SYSTEM, null, now));
        } else if (run.getStatus() == SyncRunStatus.RUNNING) {
            var previous = attempts.findFirstBySyncRunIdOrderByAttemptNumberDesc(runId);
            if (previous.isEmpty()) { reject(run, SyncFailureCode.INVALID_PAYLOAD, now); return Optional.empty(); }
            var attempt = previous.get();
            if (attempt.getStatus() == SyncAttemptStatus.RUNNING) {
                if (now.isBefore(attempt.getLeaseExpiresAt())) return Optional.empty();
                boolean canRetry = retry.canRetry(SyncFailureCode.LEASE_EXPIRED, attempt.getAttemptNumber());
                attempt.expire(now, canRetry ? now.plus(retry.delayAfter(attempt.getAttemptNumber())) : null);
                if (!canRetry) reject(run, SyncFailureCode.RETRY_LIMIT, now);
                return Optional.empty();
            }
            if (attempt.getNextAttemptAt() == null) { reject(run, SyncFailureCode.RETRY_LIMIT, now); return Optional.empty(); }
            if (now.isBefore(attempt.getNextAttemptAt())) return Optional.empty();
            if (run.getAttemptNumber() >= retry.maxAttempts()) { reject(run, SyncFailureCode.RETRY_LIMIT, now); return Optional.empty(); }
        } else return Optional.empty();
        if (!source.isActive() || source.getType() != AccountingSourceType.QUESTOR) {
            reject(run, SyncFailureCode.SOURCE_NOT_AVAILABLE, now); return Optional.empty();
        }
        if (!requestStillAuthorized(run, source)) {
            reject(run, SyncFailureCode.ACCESS_REVOKED, now); return Optional.empty();
        }
        if (run.getMode() != SyncRunMode.INITIAL) {
            reject(run, SyncFailureCode.UNSUPPORTED_MODE, now); return Optional.empty();
        }
        AccountingReadRequest request;
        try {
            request = new AccountingReadRequest(source.getId(), source.getCompany().getId(), source.getType(),
                    source.getExternalReference(), source.getCompany().getCnpj(), run.getStartDate(), run.getEndDate());
        } catch (IllegalArgumentException invalidContext) {
            reject(run, SyncFailureCode.INVALID_PAYLOAD, now); return Optional.empty();
        }
        int number = run.beginAttempt();
        runs.flush();
        attempts.save(new SyncAttempt(runId, number, run.getVersion(), now, retry.leaseDuration(), agent));
        return Optional.of(new ClaimedSyncRun(run.getId(), run.getVersion(), run.getMode(), request, agent));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SyncFailureDisposition failIfCurrent(ClaimedSyncRun claim, SyncFailureCode code) {
        return failIfCurrent(claim, code, null);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SyncFailureDisposition failIfCurrent(
            ClaimedSyncRun claim,
            SyncFailureCode code,
            AccountingConflictDiagnosticCode diagnosticCode) {
        transactions.requireReadCommitted();
        var locked = lock(claim.runId(), claim.request().accountingSourceId());
        if (locked.isEmpty()) return SyncFailureDisposition.STALE;
        if (!agentIsCurrent(claim.agent(), locked.get().source())) return SyncFailureDisposition.STALE;
        var run = locked.get().run();
        Instant now = clock.instant();
        var attempt = currentAttempt(run, claim, now);
        if (attempt.isEmpty()) return SyncFailureDisposition.STALE;
        boolean canRetry = retry.canRetry(code, attempt.get().getAttemptNumber());
        attempt.get().fail(code, diagnosticCode, now,
                canRetry ? now.plus(retry.delayAfter(attempt.get().getAttemptNumber())) : null);
        if (canRetry) return SyncFailureDisposition.RETRY_SCHEDULED;
        boolean exhausted = code == SyncFailureCode.READ_FAILED || code == SyncFailureCode.PUBLICATION_FAILED;
        reject(run, exhausted && retry.maxAttempts() > 1 ? SyncFailureCode.RETRY_LIMIT : code, now);
        return SyncFailureDisposition.TERMINAL_FAILURE;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean renewLease(ClaimedSyncRun claim) {
        transactions.requireReadCommitted();
        var locked = lock(claim.runId(), claim.request().accountingSourceId());
        if (locked.isEmpty()) return false;
        var source = locked.get().source(); var run = locked.get().run(); Instant now = clock.instant();
        var attempt = currentAttempt(run, claim, now);
        if (attempt.isEmpty() || !agentIsCurrent(claim.agent(), source) || !source.isActive()
                || !requestStillAuthorized(run, source)) return false;
        attempt.get().renew(now, retry.leaseDuration());
        return true;
    }

    private Optional<SyncAttempt> currentAttempt(SyncRun run, ClaimedSyncRun claim, Instant now) {
        if (run.getStatus() != SyncRunStatus.RUNNING || run.getVersion() != claim.version() || run.getMode() != claim.mode())
            return Optional.empty();
        return attempts.findBySyncRunIdAndFenceVersion(run.getId(), claim.version())
                .filter(attempt -> attempt.getAgent().equals(claim.agent()) && attempt.isLive(now));
    }
    private boolean requestStillAuthorized(SyncRun run, AccountingSource source) {
        return run.isSystemRequested()
                || permissions.hasFreshPermission(
                        run.getRequestedByUserId(),
                        source.getCompany().getId(),
                        CompanyPermission.QUESTOR_SYNC);
    }

    private boolean agentIsCurrent(SyncClaimAgent agent, AccountingSource source) {
        if (!agent.isConnector()) return source.getConnectionMode() == AccountingConnectionMode.DIRECT;
        var authorization = agents.getIfUnique();
        return source.getConnectionMode() == AccountingConnectionMode.CONNECTOR && authorization != null
                && authorization.isCurrent(agent, source.getId());
    }

    private Optional<LockedRun> lock(UUID runId, UUID expectedSource) {
        var sourceId = runs.findSourceIdByRunId(runId);
        if (sourceId.isEmpty() || (expectedSource != null && !sourceId.get().equals(expectedSource))) return Optional.empty();
        var source = sources.findLockedForSyncById(sourceId.get());
        if (source.isEmpty()) return Optional.empty();
        return runs.findByIdAndAccountingSourceId(runId, sourceId.get()).map(run -> new LockedRun(run, source.get()));
    }
    private void reject(SyncRun run, SyncFailureCode code, Instant now) {
        run.fail(code, now);
        events.save(new SyncRunEvent(run, SyncRunActorType.SYSTEM, null, now));
    }
    private record LockedRun(SyncRun run, AccountingSource source) { }
}

