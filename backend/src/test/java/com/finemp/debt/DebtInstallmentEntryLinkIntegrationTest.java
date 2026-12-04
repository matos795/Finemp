package com.finemp.debt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.*;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * #772 — vínculo parcela ↔ FinancialEntry sobre PostgreSQL real: situação derivada no
 * cronograma, isolamento por Company, duplicidade e edição do acordo com vínculo.
 */
@SpringBootTest(properties = {
        "finemp.finance.catalog.enabled=true",
        "finemp.finance.entries.enabled=true"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class DebtInstallmentEntryLinkIntegrationTest {

    @Autowired DebtInstallmentEntryLinkService links;
    @Autowired DebtAgreementRepository debts;
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired FinancialEntryRepository entries;
    @Autowired CompanyRepository companies;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    long sequence = 1;

    @Test
    void scheduleDerivesStatusFromLinkedEntriesAndReversalReopens() throws Exception {
        var f = fixture("41414141000101");
        var debt = debt(f.company(), 3); // venc. 31/01, 28/02, 31/03 de 2026; 300,00 de principal por parcela

        // Parcela 1: principal baixado + juros baixado ⇒ PAID com a maior data de pagamento.
        links.link(f.manager().getId(), f.company().getId(), debt.getId(), 1,
                entry(f, "300.00", "2020-01-31", "2020-01-30", "300.00"), DebtInstallmentComponent.PRINCIPAL);
        links.link(f.manager().getId(), f.company().getId(), debt.getId(), 1,
                entry(f, "9.00", "2020-01-31", "2020-02-02", "9.50"), DebtInstallmentComponent.INTEREST);
        // Parcela 2: só o principal, em aberto e vencido ⇒ OVERDUE.
        UUID overdue = entry(f, "300.00", "2020-02-28", null, null);
        links.link(f.manager().getId(), f.company().getId(), debt.getId(), 2, overdue, DebtInstallmentComponent.PRINCIPAL);
        // Parcela 3: sem vínculo ⇒ SCHEDULED.

        schedule(f, debt)
                .andExpect(jsonPath("$[0].status").value("PAID"))
                .andExpect(jsonPath("$[0].paymentDate").value("2020-02-02"))
                .andExpect(jsonPath("$[0].paidAmount").value("309.50"))
                // O cronograma contratual não muda: dinheiro do pagamento fica no lançamento.
                .andExpect(jsonPath("$[0].amortizationAmount").value("300.00"))
                .andExpect(jsonPath("$[1].status").value("OVERDUE"))
                .andExpect(jsonPath("$[1].paymentDate").doesNotExist())
                .andExpect(jsonPath("$[1].paidAmount").value("0.00"))
                .andExpect(jsonPath("$[2].status").value("SCHEDULED"));

        // Baixa e estorno (fato do lançamento) mudam a situação sem tocar na parcela.
        jdbc.update("UPDATE financial_entries SET payment_date = DATE '2020-03-01' WHERE id = ?", overdue);
        schedule(f, debt).andExpect(jsonPath("$[1].status").value("PAID"));
        jdbc.update("UPDATE financial_entries SET payment_date = NULL WHERE id = ?", overdue);
        schedule(f, debt).andExpect(jsonPath("$[1].status").value("OVERDUE"));
    }

    @Test
    void batchSituationsReuseTheSameDerivedFinancialFacts() {
        var f = fixture("41414141000896");
        var debt = debt(f.company(), 3);

        UUID paid = entry(f, "300.00", "2026-01-31", "2026-01-30", "300.00");
        UUID overdue = entry(f, "300.00", "2026-02-28", null, null);
        links.link(
                f.manager().getId(),
                f.company().getId(),
                debt.getId(),
                1,
                paid,
                DebtInstallmentComponent.PRINCIPAL);
        links.link(
                f.manager().getId(),
                f.company().getId(),
                debt.getId(),
                2,
                overdue,
                DebtInstallmentComponent.PRINCIPAL);

        var installmentIds = debt.getInstallments().stream()
                .map(DebtInstallment::getId)
                .toList();

        var situations = links.situationsForInstallments(
                f.company().getId(),
                installmentIds);

        assertThat(situations.get(installmentIds.get(0)).status())
                .isEqualTo(DebtInstallmentStatus.PAID);
        assertThat(situations.get(installmentIds.get(0)).paymentDate())
                .isEqualTo(LocalDate.of(2026, 1, 30));
        assertThat(situations.get(installmentIds.get(0)).paidAmount())
                .isEqualByComparingTo("300.00");

        assertThat(situations.get(installmentIds.get(1)).status())
                .isEqualTo(DebtInstallmentStatus.OVERDUE);

        // Sem vínculo continua ausente do mapa: o consumidor aplica SCHEDULED como default.
        assertThat(situations).doesNotContainKey(installmentIds.get(2));
    }

    @Test
    void linksAreCompanyScopedUniqueAndOnlyForExpenses() {
        var f = fixture("41414141000292");
        var other = fixture("41414141000373");
        var debt = debt(f.company(), 2);
        UUID foreignEntry = entry(other, "300.00", "2026-01-31", null, null);
        UUID income = incomeEntry(f);
        UUID entry = entry(f, "300.00", "2026-01-31", null, null);
        UUID actor = f.manager().getId();
        UUID company = f.company().getId();

        assertThatThrownBy(() -> links.link(actor, company, debt.getId(), 1, foreignEntry, DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(SaasResourceNotFoundException.class);
        assertThatThrownBy(() -> links.link(actor, company, debt.getId(), 1, income, DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> links.link(actor, company, debt.getId(), 9, entry, DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(SaasResourceNotFoundException.class);
        // Acordo de outra Company não é alcançado pelo caminho desta.
        var foreignDebt = debt(other.company(), 1);
        assertThatThrownBy(() -> links.link(actor, company, foreignDebt.getId(), 1, entry, DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(SaasResourceNotFoundException.class);

        links.link(actor, company, debt.getId(), 1, entry, DebtInstallmentComponent.PRINCIPAL);
        // O mesmo lançamento não cobre duas parcelas, nem a parcela tem dois "principais".
        assertThatThrownBy(() -> links.link(actor, company, debt.getId(), 2, entry, DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(DebtLinkedEntriesConflictException.class);
    }

    @Test
    void linkedEntryCannotBeTurnedIntoIncome() {
        var f = fixture("41414141000616");
        var debt = debt(f.company(), 1);
        UUID entry = entry(f, "300.00", "2026-01-31", null, null);
        links.link(f.manager().getId(), f.company().getId(), debt.getId(), 1, entry, DebtInstallmentComponent.PRINCIPAL);

        // O comando de edição de lançamento permite trocar a direção; o banco preserva o invariante.
        assertThatThrownBy(() -> {
            jdbc.update("UPDATE financial_entries SET direction = 'INCOME', category_id = ? WHERE id = ?",
                    f.income(), entry);
        }).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void unlinkedEntryCanStillChangeDirection() {
        var f = fixture("41414141000705");
        UUID entry = entry(f, "300.00", "2026-01-31", null, null);
        jdbc.update("UPDATE financial_entries SET direction = 'INCOME', category_id = ? WHERE id = ?",
                f.income(), entry);
        assertThat(jdbc.queryForObject("SELECT direction FROM financial_entries WHERE id = ?", String.class, entry))
                .isEqualTo("INCOME");
    }

    @Test
    void linkingRequiresFreshDebtAndEntryManagePermissions() {
        var f = fixture("41414141000454");
        var debt = debt(f.company(), 1);
        UUID entry = entry(f, "300.00", "2026-01-31", null, null);

        assertThatThrownBy(() -> links.link(f.viewer().getId(), f.company().getId(), debt.getId(), 1, entry,
                DebtInstallmentComponent.PRINCIPAL))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM debt_installment_entry_links", Integer.class)).isZero();
    }

    @Test
    void editingAnAgreementWithLinkedEntriesFailsClosedAndDeletingTheEntryIsRestricted() throws Exception {
        var f = fixture("41414141000535");
        var debt = debt(f.company(), 2);
        UUID entry = entry(f, "300.00", "2026-01-31", null, null);
        links.link(f.manager().getId(), f.company().getId(), debt.getId(), 1, entry, DebtInstallmentComponent.PRINCIPAL);

        mvc.perform(put("/api/companies/{companyId}/debts/{debtId}", f.company().getId(), debt.getId())
                        .with(user(new UserAccountPrincipal(f.manager()))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"origin":"TAX","description":"Parcelamento sintético","amortizationSystem":"SAC",
                                 "principalAmount":"900.00","installmentCount":3,"inputRate":"0",
                                 "inputRatePeriod":"MONTHLY","firstDueDate":"2026-01-31","expectedVersion":%d}
                                """.formatted(debt.getVersion())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEBT_HAS_LINKED_ENTRIES"));

        assertThatThrownBy(() -> {
            jdbc.update("DELETE FROM financial_entries WHERE id = ?", entry);
        }).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    private org.springframework.test.web.servlet.ResultActions schedule(Fixture f, DebtAgreement debt) throws Exception {
        return mvc.perform(get("/api/companies/{companyId}/debts/{debtId}/schedule", f.company().getId(), debt.getId())
                        .with(user(new UserAccountPrincipal(f.viewer()))))
                .andExpect(status().isOk());
    }

    private DebtAgreement debt(Company company, int installments) {
        return debts.saveAndFlush(new DebtAgreement(
                company,
                null,
                new DebtAgreementValues(
                        DebtOrigin.TAX,
                        "Parcelamento sintético",
                        DebtAmortizationSystem.SAC,
                        new BigDecimal("300.00").multiply(BigDecimal.valueOf(installments)),
                        installments,
                        BigDecimal.ZERO,
                        DebtRateInputPeriod.MONTHLY,
                        null,
                        LocalDate.of(2026, 1, 31))));
    }

    private UUID entry(Fixture f, String nominal, String due, String paid, String actual) {
        var dueDate = LocalDate.parse(due);
        var values = new FinancialEntryValues(
                FinancialDirection.EXPENSE,
                "Parcela sintética", new BigDecimal(nominal), dueDate, dueDate, YearMonth.from(dueDate), dueDate,
                paid == null ? null : LocalDate.parse(paid), actual == null ? null : new BigDecimal(actual),
                f.bank(), f.expense(), null, null, null, "", "SYNTHETIC", "");
        return entries.saveAndFlush(new FinancialEntry(f.company(), values, f.manager().getId())).getId();
    }

    private UUID incomeEntry(Fixture f) {
        var date = LocalDate.of(2026, 1, 31);
        var values = new FinancialEntryValues(
                FinancialDirection.INCOME,
                "Receita sintética", new BigDecimal("10.00"), date, date, YearMonth.from(date), date,
                null, null, f.bank(), f.income(), null, null, null, "", "SYNTHETIC", "");
        return entries.saveAndFlush(new FinancialEntry(f.company(), values, f.manager().getId())).getId();
    }

    private Fixture fixture(String taxId) {
        var company = companies.saveAndFlush(new Company("Synthetic Debt Link " + taxId, taxId));
        var manager = users.saveAndFlush(new UserAccount("Synthetic Debt Manager", UUID.randomUUID() + "@example.invalid", "hash"));
        var viewer = users.saveAndFlush(new UserAccount("Synthetic Debt Viewer", UUID.randomUUID() + "@example.invalid", "hash"));
        grants.saveAndFlush(new CompanyAccessGrant(manager, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL,
                Set.of(CompanyPermission.DEBT_MANAGE, CompanyPermission.FINANCIAL_ENTRY_MANAGE)));
        grants.saveAndFlush(new CompanyAccessGrant(viewer, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL,
                Set.of(CompanyPermission.DEBT_VIEW)));
        UUID bank = banks.saveAndFlush(new BankAccount(company, "Synthetic bank", BankAccountType.CURRENT,
                new BigDecimal("0.00"), LocalDate.of(2020, 1, 1), true)).getId();
        return new Fixture(company, manager, viewer, bank,
                category(company, FinancialDirection.EXPENSE, CashActivity.FINANCING, OperationalDreLine.DFIN),
                category(company, FinancialDirection.INCOME, CashActivity.OPERATING, OperationalDreLine.REC));
    }

    private UUID category(Company company, FinancialDirection direction, CashActivity activity, OperationalDreLine dre) {
        var group = FinancialCategory.group(company, direction, sequence++, "Synthetic " + dre + " " + activity);
        group.updateGroup("Synthetic " + dre + " " + activity, activity, dre, null);
        group = categories.saveAndFlush(group);
        return categories.saveAndFlush(FinancialCategory.subcategory(group, 1, "Synthetic child")).getId();
    }

    private record Fixture(Company company, UserAccount manager, UserAccount viewer, UUID bank, UUID expense, UUID income) {
    }
}
