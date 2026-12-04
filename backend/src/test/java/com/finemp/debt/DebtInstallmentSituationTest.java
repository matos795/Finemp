package com.finemp.debt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #772: situação da parcela derivada dos lançamentos (referência: situacaoDiv). */
class DebtInstallmentSituationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);

    @Test
    void withoutLinkedEntriesTheInstallmentIsOnlyScheduled() {
        var situation = DebtInstallmentSituation.derive(List.of(), TODAY);
        assertThat(situation.status()).isEqualTo(DebtInstallmentStatus.SCHEDULED);
        assertThat(situation.paymentDate()).isNull();
        assertThat(situation.paidAmount()).isEqualByComparingTo("0.00");
    }

    @Test
    void openEntryNotYetDueIsOpenAndPastDueIsOverdue() {
        assertThat(DebtInstallmentSituation.derive(List.of(open("2026-03-10")), TODAY).status())
                .isEqualTo(DebtInstallmentStatus.OPEN);
        assertThat(DebtInstallmentSituation.derive(List.of(open("2026-03-09")), TODAY).status())
                .isEqualTo(DebtInstallmentStatus.OVERDUE);
    }

    @Test
    void paidOnlyWhenEveryLinkedEntryIsSettled() {
        var principalOnly = DebtInstallmentSituation.derive(
                List.of(paid("2026-02-28", "2026-02-27", "900.00"), open("2026-02-28")),
                TODAY);
        assertThat(principalOnly.status()).isEqualTo(DebtInstallmentStatus.OVERDUE);
        assertThat(principalOnly.paymentDate()).isNull();
        assertThat(principalOnly.paidAmount()).isEqualByComparingTo("900.00");

        var both = DebtInstallmentSituation.derive(
                List.of(paid("2026-02-28", "2026-02-27", "900.00"), paid("2026-02-28", "2026-03-02", "45.10")),
                TODAY);
        assertThat(both.status()).isEqualTo(DebtInstallmentStatus.PAID);
        assertThat(both.paymentDate()).isEqualTo(LocalDate.of(2026, 3, 2));
        assertThat(both.paidAmount()).isEqualByComparingTo("945.10");
    }

    @Test
    void invalidFactsFailClosed() {
        assertThatThrownBy(() -> DebtInstallmentSituation.derive(List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DebtInstallmentSituation.EntryFact(null, null, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static DebtInstallmentSituation.EntryFact open(String due) {
        return new DebtInstallmentSituation.EntryFact(LocalDate.parse(due), null, new BigDecimal("100.00"));
    }

    private static DebtInstallmentSituation.EntryFact paid(String due, String payment, String amount) {
        return new DebtInstallmentSituation.EntryFact(
                LocalDate.parse(due), LocalDate.parse(payment), new BigDecimal(amount));
    }
}
