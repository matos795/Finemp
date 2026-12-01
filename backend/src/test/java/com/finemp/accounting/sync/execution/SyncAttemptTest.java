package com.finemp.accounting.sync.execution;

import static org.assertj.core.api.Assertions.*;

import com.finemp.accounting.sync.SyncFailureCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SyncAttemptTest {

    @Test
    void shouldKeepSanitizedDiagnosticOnlyForDataConflict() {
        var now = Instant.parse("2026-12-01T12:00:00Z");
        var attempt = new SyncAttempt(UUID.randomUUID(), 1, 0, now, Duration.ofMinutes(5));

        attempt.fail(
                SyncFailureCode.DATA_CONFLICT,
                AccountingConflictDiagnosticCode.MOVEMENT_AMOUNT_MISMATCH,
                now.plusSeconds(1),
                null);

        assertThat(attempt.getFailureCode()).isEqualTo(SyncFailureCode.DATA_CONFLICT);
        assertThat(attempt.getDiagnosticCode())
                .isEqualTo(AccountingConflictDiagnosticCode.MOVEMENT_AMOUNT_MISMATCH);
    }

    @Test
    void shouldRejectConflictDiagnosticForAnotherFailureCode() {
        var now = Instant.parse("2026-12-01T12:00:00Z");
        var attempt = new SyncAttempt(UUID.randomUUID(), 1, 0, now, Duration.ofMinutes(5));

        assertThatThrownBy(() -> attempt.fail(
                SyncFailureCode.READ_FAILED,
                AccountingConflictDiagnosticCode.MOVEMENT_AMOUNT_MISMATCH,
                now.plusSeconds(1),
                null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
