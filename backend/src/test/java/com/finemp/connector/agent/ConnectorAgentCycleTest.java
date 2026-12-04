package com.finemp.connector.agent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.finemp.accounting.canonical.v2.*;
import com.finemp.accounting.reading.*;
import com.finemp.accounting.source.AccountingSourceType;
import com.finemp.accounting.sync.*;
import com.finemp.accounting.sync.execution.SyncAttemptStatus;
import com.finemp.connector.completion.ConnectorWorkResult;
import com.finemp.connector.work.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;

class ConnectorAgentCycleTest {
    private final FinempConnectorClient client=mock(FinempConnectorClient.class);
    private final AccountingSourceSnapshotReader reader=mock(AccountingSourceSnapshotReader.class);
    private final CanonicalAccountingBatchReader v2Reader=mock(CanonicalAccountingBatchReader.class);
    private final Instant server=Instant.parse("2026-07-01T12:00:00Z");
    private final ConnectorWorkResponse work=work(300000);
    private final AccountingSourceSnapshot snapshot=new AccountingSourceSnapshot(new ExternalCompanyIdentity("57","52525252000152"),List.of());
    @Test void shouldKeepUsingV1WhenTheLeaseDoesNotAdvertiseV2() {
        prepare(work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
        when(reader.readSnapshot(work.context())).thenReturn(snapshot);
        when(client.complete(work,snapshot)).thenReturn(receipt(SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        verify(v2Reader,never()).readBatch(any());
        verify(client,never()).prepareV2(any(),any());
        verify(client,never()).completePreparedV2(any(),any());
        verify(client).complete(work,snapshot);
    }

    @Test void shouldUseV2OnlyWhenNegotiatedAndDatasetsAreAccepted() {
        var v2Work=workV2(Set.of(1,2),Set.of(AccountingDataset.CHART));
        var batch=canonicalBatch(Set.of(AccountingDataset.CHART));
        prepare(v2Work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
        when(v2Reader.readBatch(v2Work.context())).thenReturn(batch);
        byte[] prepared={1,2,3};
        when(client.prepareV2(v2Work,batch)).thenReturn(prepared);
        when(client.completePreparedV2(v2Work,prepared)).thenReturn(receipt(v2Work,SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        var order=inOrder(client,v2Reader);
        order.verify(client).claim();
        order.verify(v2Reader).readBatch(v2Work.context());
        order.verify(client).prepareV2(v2Work,batch);
        order.verify(client).completePreparedV2(v2Work,prepared);
        verify(reader,never()).readSnapshot(any());
        verify(client,never()).complete(any(),any());
    }

    @Test void shouldFallbackWholeBatchToV1WhenV2ProducesAnUnacceptedDataset() {
        var v2Work=workV2(Set.of(1,2),Set.of(AccountingDataset.MOVEMENTS));
        var batch=canonicalBatch(Set.of(AccountingDataset.CHART));
        prepare(v2Work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
        when(v2Reader.readBatch(v2Work.context())).thenReturn(batch);
        when(reader.readSnapshot(v2Work.context())).thenReturn(snapshot);
        when(client.complete(v2Work,snapshot)).thenReturn(receipt(v2Work,SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        verify(v2Reader).readBatch(v2Work.context());
        verify(client,never()).completeV2(any(),any());
        verify(reader).readSnapshot(v2Work.context());
        verify(client).complete(v2Work,snapshot);
    }

    @Test void shouldNotRejectImmediateV1FallbackAfterV2ReadCompletes() {
        for (int attempt = 0; attempt < 100; attempt++) {
            reset(client, reader, v2Reader);
            var v2Work=workV2(Set.of(1,2),Set.of(AccountingDataset.MOVEMENTS));
            var batch=canonicalBatch(Set.of(AccountingDataset.CHART));
            prepare(v2Work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
            when(v2Reader.readBatch(v2Work.context())).thenReturn(batch);
            when(reader.readSnapshot(v2Work.context())).thenReturn(snapshot);
            when(client.complete(v2Work,snapshot)).thenReturn(receipt(v2Work,SyncAttemptStatus.SUCCEEDED));

            try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2))) {
                assertThat(agent.runOnce())
                        .as("fallback attempt %s", attempt)
                        .isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
            }
        }
    }

    @Test void shouldReportLocalV2WireBudgetFailureWithoutCreatingPendingSubmission() {
        var v2Work=workV2(Set.of(1,2),Set.of(AccountingDataset.CHART));
        var batch=canonicalBatch(Set.of(AccountingDataset.CHART));
        prepare(v2Work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
        when(v2Reader.readBatch(v2Work.context())).thenReturn(batch);
        when(client.prepareV2(v2Work,batch))
                .thenThrow(new ConnectorClientException(ConnectorClientException.Kind.RESOURCE_LIMIT));
        when(client.fail(v2Work,SyncFailureCode.RESOURCE_LIMIT))
                .thenReturn(receipt(v2Work,SyncAttemptStatus.FAILED));

        try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);
        }

        verify(client).prepareV2(v2Work,batch);
        verify(client,never()).completePreparedV2(any(),any());
        verify(client,never()).result(v2Work);
        verify(client).fail(v2Work,SyncFailureCode.RESOURCE_LIMIT);
    }

    @Test void shouldNeverReplayV2AfterAnUncertainCompletion() {
        var nanos=new AtomicLong();
        var v2Work=workV2(Set.of(1,2),Set.of(AccountingDataset.CHART));
        var batch=canonicalBatch(Set.of(AccountingDataset.CHART));
        prepare(v2Work);when(v2Reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);
        when(v2Reader.readBatch(v2Work.context())).thenReturn(batch);
        byte[] prepared={4,5,6};
        when(client.prepareV2(v2Work,batch)).thenReturn(prepared);
        when(client.completePreparedV2(v2Work,prepared)).thenThrow(new ConnectorClientException(ConnectorClientException.Kind.TIMEOUT));
        when(client.result(v2Work)).thenReturn(receipt(v2Work,SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,v2Reader,Duration.ofSeconds(2),nanos::get)) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.PENDING);
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.RETRY_LATER);
            nanos.set(TimeUnit.SECONDS.toNanos(5));
            assertThat(afterWorkerCleanup(agent)).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        verify(v2Reader,times(1)).readBatch(any());
        verify(client,times(1)).prepareV2(any(),any());
        verify(client,times(1)).completePreparedV2(any(),any());
        verify(client).result(v2Work);
        verify(reader,never()).readSnapshot(any());
    }

    @Test void shouldReadTheClaimedContextAndPublishOnlyTheVerifiedSnapshot() {
        prepare(work);when(reader.readSnapshot(work.context())).thenReturn(snapshot);when(client.complete(work,snapshot)).thenReturn(receipt(SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        var order=inOrder(client,reader);order.verify(client).claim();order.verify(reader).readSnapshot(work.context());order.verify(client).complete(work,snapshot);
    }
    @Test void shouldReportObservedMismatchWithoutSendingAnyMovements() {
        prepare(work);when(reader.readSnapshot(work.context())).thenReturn(new AccountingSourceSnapshot(new ExternalCompanyIdentity("58",snapshot.identity().cnpj()),List.of()));
        when(client.fail(work,SyncFailureCode.IDENTITY_MISMATCH)).thenReturn(receipt(SyncAttemptStatus.FAILED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);}
        verify(client).fail(work,SyncFailureCode.IDENTITY_MISMATCH);verify(client,never()).complete(any(),any());
    }
    @Test void shouldKeepConfigurationFailureSeparateFromTransientReadFailure() {
        prepare(work);when(reader.readSnapshot(work.context())).thenThrow(new AccountingIdentityConfigurationException());
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.HALTED);assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.HALTED);
        }
        verify(client,never()).fail(any(),any());verify(client,never()).complete(any(),any());verify(client,times(1)).claim();
    }
    @Test void shouldReportUnexpectedSourceDataAsInvalidPayloadWithoutPublishing() {
        prepare(work);when(reader.readSnapshot(work.context())).thenThrow(new AccountingUnexpectedSourceDataException());
        when(client.fail(work,SyncFailureCode.INVALID_PAYLOAD)).thenReturn(receipt(SyncAttemptStatus.FAILED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);}
        verify(client).fail(work,SyncFailureCode.INVALID_PAYLOAD);verify(client,never()).complete(any(),any());
    }
    @Test void shouldReportTransientReadFailureWithOnlyTheAllowedCode() {
        prepare(work);when(reader.readSnapshot(work.context())).thenThrow(new IllegalStateException("synthetic private driver detail"));
        when(client.fail(work,SyncFailureCode.READ_FAILED)).thenReturn(receipt(SyncAttemptStatus.FAILED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);}
        verify(client).fail(work,SyncFailureCode.READ_FAILED);verify(client,never()).complete(any(),any());
    }
    @Test void shouldResolveAnUncertainAttemptBeforeClaimingOrReplayingAnything() {
        prepare(work);when(reader.readSnapshot(work.context())).thenReturn(snapshot);when(client.complete(work,snapshot)).thenReturn(receipt(SyncAttemptStatus.RUNNING));
        when(client.result(work)).thenReturn(receipt(SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.PENDING);assertThat(afterWorkerCleanup(agent)).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        verify(client,times(1)).claim();verify(reader,times(1)).readSnapshot(any());verify(client,times(1)).complete(any(),any());verify(client).result(work);
    }
    @Test void shouldNotOverlapReadThatIgnoresInterruptionAfterItsBudgetExpires() throws Exception {
        prepare(work);var release=new CountDownLatch(1);var entered=new CountDownLatch(1);var exited=new CountDownLatch(1);
        when(reader.readSnapshot(any())).thenAnswer(call->{entered.countDown();try{while(release.getCount()>0){try{release.await();}catch(InterruptedException ignored){}}return snapshot;}finally{exited.countDown();}});
        when(client.fail(work,SyncFailureCode.RESOURCE_LIMIT)).thenReturn(receipt(SyncAttemptStatus.FAILED));
        var nanos=new AtomicLong();var caller=Executors.newSingleThreadExecutor();
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofMillis(100),nanos::get)) {
            var result=caller.submit(agent::runOnce);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();
            nanos.set(Duration.ofMillis(100).toNanos());assertThat(result.get(5,TimeUnit.SECONDS)).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.BUSY);verify(client,times(1)).claim();
        }finally{release.countDown();caller.shutdownNow();assertThat(exited.await(5,TimeUnit.SECONDS)).isTrue();}
        verify(client,never()).complete(any(),any());
    }
    @Test void shouldTreatAnExplicitlyCancelledRunAsTerminalWithoutReplayingOrReportingFailure() {
        prepare(work);when(reader.readSnapshot(work.context())).thenReturn(snapshot);
        var cancelled=new ConnectorWorkResult(work.attemptId(),work.runId(),1,true,SyncAttemptStatus.RUNNING,SyncRunStatus.CANCELLED,
                work.leaseExpiresAt(),null,null,null,null,null,null);
        when(client.complete(work,snapshot)).thenReturn(cancelled);
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))){
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.FAILED);
        }
        verify(client,times(1)).complete(work,snapshot);verify(client,never()).fail(any(),any());
    }
    @Test void shouldStopPublicationWhenTheHeartbeatIsLostDuringRead() throws Exception {
        var shortWork=work(300);prepare(shortWork);var entered=new CountDownLatch(1);var beat=new CountDownLatch(1);
        when(reader.readSnapshot(any())).thenAnswer(call->{entered.countDown();new CountDownLatch(1).await();return snapshot;});
        when(client.heartbeat(shortWork)).thenAnswer(call->{beat.countDown();throw new ConnectorClientException(ConnectorClientException.Kind.CREDENTIAL,401,0);});
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.HALTED);
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.HALTED);
            assertThat(entered.await(1,TimeUnit.SECONDS)).isTrue();assertThat(beat.await(1,TimeUnit.SECONDS)).isTrue();
        }
        verify(client,times(1)).claim();
        verify(client,never()).complete(any(),any());verify(client,never()).fail(any(),any());
    }
    @Test void shouldHonorHeartbeatRetryAfterBeforeAnyNewClaim() {
        var shortWork=work(600);prepare(shortWork);var nanos=new AtomicLong();
        when(client.claim()).thenReturn(Optional.of(shortWork),Optional.empty());
        when(reader.readSnapshot(any())).thenAnswer(call->{new CountDownLatch(1).await();return snapshot;});
        when(client.heartbeat(shortWork)).thenThrow(new ConnectorClientException(ConnectorClientException.Kind.HTTP,429,12));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2),nanos::get)) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.RETRY_LATER);
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.RETRY_LATER);verify(client,times(1)).claim();
            nanos.set(Duration.ofSeconds(12).toNanos());assertThat(afterWorkerCleanup(agent)).isEqualTo(ConnectorAgentCycle.Outcome.IDLE);
        }
        verify(client,times(2)).claim();verify(client,never()).complete(any(),any());verify(client,never()).fail(any(),any());
    }
    @Test void shouldNotReadWhenTheSourceTypeIsNotConfiguredAndShouldStopAfterClose() {
        when(client.claim()).thenReturn(Optional.of(work));
        var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2));
        assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.HALTED);agent.close();
        assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.STOPPED);verify(reader,never()).readSnapshot(any());
    }
    @Test void shouldConsumeClaimRoundTripFromTheRelativeLeaseAndIgnoreLocalCalendarClock() {
        var nanos=new AtomicLong();prepare(work);
        when(client.claim()).thenAnswer(call->{nanos.set(Duration.ofSeconds(301).toNanos());return Optional.of(work);});
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2),nanos::get)) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.RETRY_LATER);
        }
        verify(reader,never()).readSnapshot(any());verify(client,never()).complete(any(),any());
    }
    @Test void shouldRenewTheLeaseWhileReadingAndPublishAfterMultipleHeartbeats() {
        var shortWork=work(600);prepare(shortWork);var beats=new CountDownLatch(4);var number=new AtomicInteger();
        when(client.heartbeat(shortWork)).thenAnswer(call->{int n=number.incrementAndGet();beats.countDown();
            return new ConnectorLeaseResponse(shortWork.attemptId(),server.plusMillis(n*200L+600),server.plusMillis(n*200L));});
        when(reader.readSnapshot(any())).thenAnswer(call->{if(!beats.await(3,TimeUnit.SECONDS))throw new IllegalStateException("Synthetic heartbeat timeout");return snapshot;});
        when(client.complete(shortWork,snapshot)).thenReturn(receipt(shortWork,SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(4))) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        assertThat(number.get()).isGreaterThanOrEqualTo(4);verify(client).complete(shortWork,snapshot);
    }
    @Test void shouldStopOnCloseDuringReadWithoutReportingFailureOrPublishing() throws Exception {
        prepare(work);var entered=new CountDownLatch(1);
        when(reader.readSnapshot(any())).thenAnswer(call->{entered.countDown();new CountDownLatch(1).await();return snapshot;});
        var caller=Executors.newSingleThreadExecutor();var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(4));
        try {
            var result=caller.submit(agent::runOnce);assertThat(entered.await(2,TimeUnit.SECONDS)).isTrue();
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.BUSY);agent.close();
            assertThat(result.get(2,TimeUnit.SECONDS)).isEqualTo(ConnectorAgentCycle.Outcome.STOPPED);
        }finally{agent.close();caller.shutdownNow();}
        verify(client,never()).complete(any(),any());verify(client,never()).fail(any(),any());
    }
    @Test void shouldKeepPostSubmissionErrorsPendingAndRespectRateLimitBeforeTryingAgain() {
        prepare(work);when(reader.readSnapshot(any())).thenReturn(snapshot);var nanos=new AtomicLong();
        when(client.complete(work,snapshot)).thenThrow(new ConnectorClientException(ConnectorClientException.Kind.HTTP,429,12));
        when(client.result(work)).thenReturn(receipt(SyncAttemptStatus.SUCCEEDED));
        try(var agent=new ConnectorAgentCycle(client,reader,Duration.ofSeconds(2),nanos::get)) {
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.PENDING);
            assertThat(agent.runOnce()).isEqualTo(ConnectorAgentCycle.Outcome.RETRY_LATER);verify(client,never()).result(any());
            nanos.set(Duration.ofSeconds(12).toNanos());assertThat(afterWorkerCleanup(agent)).isEqualTo(ConnectorAgentCycle.Outcome.SUCCEEDED);
        }
        verify(client,times(1)).claim();verify(client,times(1)).complete(any(),any());verify(client,never()).fail(any(),any());
    }
    private ConnectorWorkResponse workV2(Set<Integer> versions,Set<AccountingDataset> datasets){
        var base=work(300000);
        return new ConnectorWorkResponse(base.attemptId(),base.runId(),base.attemptNumber(),base.mode(),
                base.leaseExpiresAt(),base.serverTime(),base.context(),versions,datasets);
    }
    private CanonicalAccountingBatch canonicalBatch(Set<AccountingDataset> datasets){
        CanonicalChartSnapshot chart=datasets.contains(AccountingDataset.CHART)
                ? new CanonicalChartSnapshot(server,List.of(new CanonicalAccountingAccount(
                        "100","1.1","Synthetic account",
                        new SourceAccountCodes("1","1","D","1","S",null,null))))
                : null;
        return new CanonicalAccountingBatch(
                CanonicalAccountingBatch.VERSION,
                snapshot.identity(),
                new SourceCapabilities(datasets,AmountSignPolicy.NON_NEGATIVE_WITH_SIDE,true),
                chart,null,null,null,null,null,null);
    }
    private ConnectorAgentCycle.Outcome afterWorkerCleanup(ConnectorAgentCycle agent){
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        var result=agent.runOnce();
        while(result==ConnectorAgentCycle.Outcome.BUSY&&System.nanoTime()<deadline){
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));result=agent.runOnce();
        }
        return result;
    }
    private void prepare(ConnectorWorkResponse item){when(client.claim()).thenReturn(Optional.of(item));when(reader.sourceType()).thenReturn(AccountingSourceType.QUESTOR);}
    private ConnectorWorkResponse work(long leaseMillis){return new ConnectorWorkResponse(UUID.randomUUID(),UUID.randomUUID(),1,SyncRunMode.INITIAL,server.plusMillis(leaseMillis),server,
            new AccountingReadRequest(UUID.randomUUID(),UUID.randomUUID(),AccountingSourceType.QUESTOR,"57","52525252000152",LocalDate.of(2026,7,1),LocalDate.of(2026,7,31)));}
    private ConnectorWorkResult receipt(SyncAttemptStatus status){return receipt(work,status);}
    private ConnectorWorkResult receipt(ConnectorWorkResponse item,SyncAttemptStatus status){return new ConnectorWorkResult(item.attemptId(),item.runId(),1,true,status,
            status==SyncAttemptStatus.SUCCEEDED?SyncRunStatus.SUCCEEDED:SyncRunStatus.RUNNING,item.leaseExpiresAt(),null,null,null,
            status==SyncAttemptStatus.SUCCEEDED?0L:null,status==SyncAttemptStatus.SUCCEEDED?0L:null,status==SyncAttemptStatus.SUCCEEDED?0L:null);}
}
