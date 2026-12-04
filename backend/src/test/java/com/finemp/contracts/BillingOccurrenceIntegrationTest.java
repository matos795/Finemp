package com.finemp.contracts;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.company.*;
import com.finemp.finance.partner.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** #383: ocorrências de cobrança persistidas por contrato + competência. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BillingOccurrenceIntegrationTest {

    @Autowired BillingOccurrenceService occurrences;
    @Autowired ContractAdjustmentService adjustmentService;
    @Autowired ContractService contractService;
    @Autowired ContractRepository contracts;
    @Autowired BusinessPartnerRepository partners;
    @Autowired CompanyRepository companies;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    Company owner, other;
    UserAccount manager, viewer, outsider;
    BusinessPartner client, otherClient, foreignClient;

    @BeforeEach
    void prepare() {
        owner = companies.saveAndFlush(new Company("Synthetic Billing Owner", "61616161000161"));
        other = companies.saveAndFlush(new Company("Synthetic Billing Other", "62626262000162"));
        manager = account("Manager");
        viewer = account("Viewer");
        outsider = account("Outsider");
        grant(manager, owner, CompanyPermission.CONTRACT_MANAGE);
        grant(viewer, owner, CompanyPermission.CONTRACT_VIEW);
        grant(outsider, owner, CompanyPermission.BANK_ACCOUNT_VIEW);
        grant(manager, other, CompanyPermission.CONTRACT_MANAGE);
        client = partner(owner, "12ABC34501DE35", "Cliente Sintético A");
        otherClient = partner(owner, "98ZYX76543WV39", "Cliente Sintético B");
        foreignClient = partner(other, "12ABC34501DE35", "Cliente Estrangeiro");
    }

    @AfterEach
    void clean() {
        for (var company : List.of(owner, other)) {
            jdbc.update("DELETE FROM billing_occurrences WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM contract_adjustments WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM contracts WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM business_partners WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM company_access_grant_permissions WHERE company_access_grant_id IN (SELECT id FROM company_access_grants WHERE company_id=?)", company.getId());
            jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", company.getId());
            jdbc.update("DELETE FROM companies WHERE id=?", company.getId());
        }
        for (var account : List.of(manager, viewer, outsider)) {
            jdbc.update("DELETE FROM user_accounts WHERE id=?", account.getId());
        }
    }

    @Test
    void generationUpToTheTargetCreatesEveryEligibleCompetenceOnce() {
        var monthly = contract(owner, client, "Honorários mensais", LocalDate.of(2026, 9, 15), null, 1, 31, false, "1000.00");
        var quarterly = contract(owner, otherClient, "Auditoria trimestral", LocalDate.of(2026, 8, 1), null, 3, 10, true, "3000.00");

        var result = occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 11));

        // Mensal: 09, 10, 11. Trimestral (âncora 08): 08 e 11.
        assertThat(result.created()).isEqualTo(5);
        assertThat(result.createdBeforeTarget()).isEqualTo(3);
        assertThat(rows(owner)).containsExactly(
                row(quarterly, "2026-08-01", "2026-09-10", "3000.00"),
                row(monthly, "2026-09-01", "2026-09-30", "1000.00"),
                row(monthly, "2026-10-01", "2026-10-31", "1000.00"),
                row(monthly, "2026-11-01", "2026-11-30", "1000.00"),
                row(quarterly, "2026-11-01", "2026-12-10", "3000.00"));

        var again = occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 11));
        assertThat(again.created()).isZero();
        assertThat(rows(owner)).hasSize(5);
    }

    @Test
    void endOfValidityAndInactiveContractsStopTheGeneration() {
        var ended = contract(owner, client, "Contrato encerrado", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), 1, 5, false, "100.00");
        contract(owner, otherClient, "Contrato inativo", LocalDate.of(2026, 1, 1), null, 1, 5, false, "100.00", false);

        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 4));

        assertThat(rows(owner)).containsExactly(
                row(ended, "2026-01-01", "2026-01-05", "100.00"),
                row(ended, "2026-02-01", "2026-02-05", "100.00"));
    }

    @Test
    void generatedAmountIsHistoricalAndSurvivesContractEdits() throws Exception {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2026, 10, 1), null, 1, 10, false, "1000.00");
        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 10));

        // Reajuste: novo valor e novo dia valem só para o que ainda não foi gerado.
        var edited = contractService.update(manager.getId(), owner.getId(), contract.getId(), request(
                client, "Honorários reajustados", LocalDate.of(2026, 10, 1), null, 1, 20, false, "1100.00", true, 0L));
        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 11));

        assertThat(rows(owner)).containsExactly(
                row(contract, "2026-10-01", "2026-10-10", "1000.00"),
                row(contract, "2026-11-01", "2026-11-20", "1100.00"));
        assertThat(jdbc.queryForList(
                "SELECT contract_version FROM billing_occurrences WHERE company_id=? ORDER BY competence",
                Long.class, owner.getId()))
                .containsExactly(0L, edited.version());

        var october = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 10), 0, 50);
        assertThat(october.contracts().items()).singleElement().satisfies(line -> {
            assertThat(line.status()).isEqualTo(BillingOccurrenceService.LineStatus.GENERATED);
            assertThat(line.amount()).isEqualByComparingTo("1000.00");
            assertThat(line.description()).isEqualTo("Honorários");
            assertThat(line.dueDate()).isEqualTo(LocalDate.of(2026, 10, 10));
        });
    }

    @Test
    void contractWithGeneratedOccurrencesKeepsItsPartner() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2026, 10, 1), null, 1, 10, false, "1000.00");
        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 10));

        assertThatThrownBy(() -> contractService.update(manager.getId(), owner.getId(), contract.getId(), request(
                otherClient, "Honorários", LocalDate.of(2026, 10, 1), null, 1, 10, false, "1000.00", true, 0L)))
                .isInstanceOf(ContractConflictException.class);
    }

    @Test
    void reportShowsGeneratedAndPendingLinesWithTotalsAndThePendingBacklog() {
        var generated = contract(owner, client, "Gerado", LocalDate.of(2026, 11, 1), null, 1, 10, false, "1000.00");
        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 11));
        contract(owner, otherClient, "Pendente com atraso", LocalDate.of(2026, 9, 1), null, 1, 31, true, "250.50");
        var expense = contract(owner, otherClient, "Despesa pendente", LocalDate.of(2026, 11, 1), null, 1, 5, false, "80.00");
        jdbc.update("UPDATE contracts SET direction='EXPENSE' WHERE id=?", expense.getId());
        contract(owner, client, "Fora do ciclo", LocalDate.of(2026, 10, 1), null, 2, 5, false, "999.00");

        var report = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 11), 0, 50);

        assertThat(report.competence()).isEqualTo("2026-11");
        assertThat(report.contracts().items()).extracting(BillingOccurrenceService.Line::description)
                .containsExactly("Despesa pendente", "Gerado", "Pendente com atraso");
        assertThat(report.contracts().items()).extracting(BillingOccurrenceService.Line::status)
                .containsExactly(
                        BillingOccurrenceService.LineStatus.PENDING,
                        BillingOccurrenceService.LineStatus.GENERATED,
                        BillingOccurrenceService.LineStatus.PENDING);
        var late = report.contracts().items().get(2);
        assertThat(late.dueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(late.occurrenceId()).isNull();
        assertThat(report.contracts().items().get(1).occurrenceId()).isNotNull();
        assertThat(report.contracts().items().get(1).contractId()).isEqualTo(generated.getId());

        assertThat(report.generatedIncome()).isEqualByComparingTo("1000.00");
        assertThat(report.generatedExpense()).isEqualByComparingTo("0.00");
        assertThat(report.pendingIncome()).isEqualByComparingTo("250.50");
        assertThat(report.pendingExpense()).isEqualByComparingTo("80.00");
        // Atraso: 09, 10 e 11; despesa: 11; bimestral fora do ciclo: só 10.
        assertThat(report.pendingThroughCompetence()).isEqualTo(5);
        assertThat(report.pendingBeforeCompetence()).isEqualTo(3);

        var paged = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 11), 1, 2);
        assertThat(paged.contracts().items()).extracting(BillingOccurrenceService.Line::description)
                .containsExactly("Pendente com atraso");
        assertThat(paged.contracts().totalItems()).isEqualTo(3);
    }

    @Test
    void companiesAndPermissionsAreIsolated() {
        contract(owner, client, "Próprio", LocalDate.of(2026, 11, 1), null, 1, 10, false, "1000.00");
        contract(other, foreignClient, "Estrangeiro", LocalDate.of(2026, 11, 1), null, 1, 10, false, "77777.00");

        assertThatThrownBy(() -> occurrences.generate(viewer.getId(), owner.getId(), YearMonth.of(2026, 11)))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(() -> occurrences.report(outsider.getId(), owner.getId(), YearMonth.of(2026, 11), 0, 50))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(() -> occurrences.generate(viewer.getId(), other.getId(), YearMonth.of(2026, 11)))
                .isInstanceOf(OrganizationAccessDeniedException.class);

        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 11));

        assertThat(rows(owner)).hasSize(1);
        assertThat(rows(other)).isEmpty();
        var report = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 11), 0, 50);
        assertThat(report.contracts().items()).extracting(BillingOccurrenceService.Line::description)
                .containsExactly("Próprio");
    }

    @Test
    void concurrentGenerationsNeverDuplicateAnOccurrence() throws Exception {
        for (int i = 0; i < 5; i++) {
            contract(owner, client, "Contrato " + i, LocalDate.of(2026, 1, 1), null, 1, 10, false, "10.00");
        }
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(4);
        try {
            var futures = new ArrayList<Future<BillingOccurrenceService.Generation>>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 6));
                }));
            }
            start.countDown();
            int created = 0;
            for (var future : futures) created += future.get(60, TimeUnit.SECONDS).created();

            assertThat(created).isEqualTo(30);
            assertThat(rows(owner)).hasSize(30).doesNotHaveDuplicates();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void httpReportAndGenerationUseTheCompanyRoutes() throws Exception {
        contract(owner, client, "Honorários", LocalDate.of(2026, 11, 1), null, 1, 10, false, "1000.00");

        mvc.perform(post("/api/companies/{companyId}/contracts/billing-occurrences/generations", owner.getId())
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetCompetence\":\"2026-11\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/companies/{companyId}/contracts/billing-occurrences/generations", owner.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetCompetence\":\"2026-11\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.targetCompetence").value("2026-11"));

        mvc.perform(post("/api/companies/{companyId}/contracts/billing-occurrences/generations", owner.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetCompetence\":\"2026-13\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/companies/{companyId}/contracts/billing-occurrences", owner.getId())
                        .with(user(new UserAccountPrincipal(viewer)))
                        .param("competence", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts.items[0].status").value("GENERATED"))
                .andExpect(jsonPath("$.contracts.items[0].amount").value("1000.00"))
                .andExpect(jsonPath("$.generatedIncome").value("1000.00"));

        mvc.perform(get("/api/companies/{companyId}/contracts/billing-occurrences", owner.getId())
                        .with(user(new UserAccountPrincipal(viewer)))
                        .param("competence", "invalid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void contractApiExposesPeriodAndDueMonth() throws Exception {
        var created = contractService.create(manager.getId(), owner.getId(), request(
                client, "Semestral", LocalDate.of(2026, 1, 1), null, 6, 31, true, "600.00", true, null));
        assertThat(created.billingPeriodMonths()).isEqualTo(6);
        assertThat(created.dueNextMonth()).isTrue();

        assertThatThrownBy(() -> contractService.create(manager.getId(), owner.getId(), request(
                client, "Inválido", LocalDate.of(2026, 1, 1), null, 4, 10, false, "600.00", true, null)))
                .isInstanceOf(IllegalArgumentException.class);

        // Clientes antigos sem os campos continuam como mensal com vencimento no mês.
        var legacy = contractService.create(manager.getId(), owner.getId(), new ContractRequest(
                client.getId(), ContractDirection.INCOME, "Legado", LocalDate.of(2026, 1, 1), null, 10, "1.00", true, null, null, null));
        assertThat(legacy.billingPeriodMonths()).isEqualTo(1);
        assertThat(legacy.dueNextMonth()).isFalse();
    }

    // ---- #810: reajuste aplicado e valor vigente por competência ----

    @Test
    void appliedAdjustmentIsDatedTwelveMonthsAfterStartAndUpdatesTheContract() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 3, 10), null, 1, 10, false, "1000.00");

        var applied = adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("4.625", null, EconomicIndexType.IPCA, 0L));

        assertThat(applied.adjustmentDate()).isEqualTo(LocalDate.of(2026, 3, 10));
        assertThat(applied.fromAmount()).isEqualByComparingTo("1000.00");
        assertThat(applied.toAmount()).isEqualByComparingTo("1046.25");
        assertThat(applied.percent()).isEqualByComparingTo("4.625");
        assertThat(contracts.findById(contract.getId()).orElseThrow().getValues().monthlyAmount())
                .isEqualByComparingTo("1046.25");

        var second = adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("10", null, null, 1L));
        assertThat(second.adjustmentDate()).isEqualTo(LocalDate.of(2027, 3, 10));
        assertThat(second.fromAmount()).isEqualByComparingTo("1046.25");
        assertThat(second.toAmount()).isEqualByComparingTo("1150.88");

        assertThat(adjustmentService.history(viewer.getId(), owner.getId(), contract.getId()))
                .extracting(ContractAdjustmentResponse::adjustmentDate)
                .containsExactly(LocalDate.of(2026, 3, 10), LocalDate.of(2027, 3, 10));
    }

    @Test
    void generationUsesTheEffectiveAmountOfEachCompetence() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 12, 1), null, 1, 5, false, "1000.00");
        adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 0L));

        occurrences.generate(manager.getId(), owner.getId(), YearMonth.of(2026, 12));

        var lines = rows(owner);
        assertThat(lines).hasSize(13);
        assertThat(lines.get(0)).isEqualTo(row(contract, "2025-12-01", "2025-12-05", "1000.00"));
        assertThat(lines.get(11)).isEqualTo(row(contract, "2026-11-01", "2026-11-05", "1000.00"));
        assertThat(lines.get(12)).isEqualTo(row(contract, "2026-12-01", "2026-12-05", "1050.00"));
    }

    @Test
    void pendingPreviewShowsTheEffectiveAmountOfTheCompetence() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 12, 1), null, 1, 5, false, "1000.00");
        adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 0L));

        var november = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 11), 0, 50);
        assertThat(november.contracts().items()).singleElement()
                .satisfies(line -> assertThat(line.amount()).isEqualByComparingTo("1000.00"));
        var december = occurrences.report(viewer.getId(), owner.getId(), YearMonth.of(2026, 12), 0, 50);
        assertThat(december.contracts().items()).singleElement()
                .satisfies(line -> assertThat(line.amount()).isEqualByComparingTo("1050.00"));
    }

    @Test
    void negativeAdjustmentWithoutConfirmationKeepsTheAmount() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1000.00");

        var zero = adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("-3", false, null, 0L));
        assertThat(zero.percent()).isEqualByComparingTo("0");
        assertThat(zero.toAmount()).isEqualByComparingTo("1000.00");

        var negative = adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("-3", true, null, 1L));
        assertThat(negative.toAmount()).isEqualByComparingTo("970.00");
    }

    @Test
    void adjustmentRejectsStaleVersionInvalidPercentAndForeignOrUnauthorizedActors() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1000.00");

        assertThatThrownBy(() -> adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 7L)))
                .isInstanceOf(ContractConflictException.class);
        for (var bad : List.of("100.01", "abc", "1.23456", "1e2", "")) {
            assertThatThrownBy(() -> adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                    new ContractAdjustmentRequest(bad, null, null, 0L)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> adjustmentService.apply(viewer.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 0L)))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThatThrownBy(() -> adjustmentService.apply(manager.getId(), other.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 0L)))
                .isInstanceOf(com.finemp.administration.SaasResourceNotFoundException.class);
        assertThatThrownBy(() -> adjustmentService.history(outsider.getId(), owner.getId(), contract.getId()))
                .isInstanceOf(OrganizationAccessDeniedException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contract_adjustments WHERE contract_id=?",
                Long.class, contract.getId())).isZero();
    }

    @Test
    void editingTheAmountAfterAnAdjustmentIsRejectedButOtherEditsAreAllowed() {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1000.00");
        adjustmentService.apply(manager.getId(), owner.getId(), contract.getId(),
                new ContractAdjustmentRequest("5", null, null, 0L));

        assertThatThrownBy(() -> contractService.update(manager.getId(), owner.getId(), contract.getId(), request(
                client, "Honorários", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1200.00", true, 1L)))
                .isInstanceOf(ContractConflictException.class)
                .extracting(e -> ((ContractConflictException) e).reason())
                .isEqualTo(ContractConflictException.Reason.AMOUNT_LOCKED_BY_ADJUSTMENTS);

        var renamed = contractService.update(manager.getId(), owner.getId(), contract.getId(), request(
                client, "Honorários renomeados", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1050.00", true, 1L));
        assertThat(renamed.description()).isEqualTo("Honorários renomeados");
    }

    @Test
    void adjustmentEndpointsAreReachableOverHttp() throws Exception {
        var contract = contract(owner, client, "Honorários", LocalDate.of(2025, 1, 1), null, 1, 5, false, "1000.00");

        mvc.perform(post("/api/companies/{companyId}/contracts/{contractId}/adjustments", owner.getId(), contract.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percent\":\"2.5\",\"indexType\":\"IGP_M\",\"expectedVersion\":0}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.toAmount").value("1025.00"))
                .andExpect(jsonPath("$.indexType").value("IGP_M"));

        mvc.perform(get("/api/companies/{companyId}/contracts/{contractId}/adjustments", owner.getId(), contract.getId())
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].percent").value("2.5000"));

        mvc.perform(put("/api/companies/{companyId}/contracts/{contractId}", owner.getId(), contract.getId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessPartnerId\":\"" + client.getId() + "\",\"direction\":\"INCOME\","
                                + "\"description\":\"Honorários\",\"startDate\":\"2025-01-01\",\"billingDay\":5,"
                                + "\"monthlyAmount\":\"1.00\",\"active\":true,\"expectedVersion\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONTRACT_AMOUNT_LOCKED_BY_ADJUSTMENTS"));
    }

    private List<String> rows(Company company) {
        return jdbc.query("""
                SELECT contract_id, competence, due_date, amount
                  FROM billing_occurrences
                 WHERE company_id=?
                 ORDER BY competence, due_date, contract_id
                """,
                (rs, i) -> rs.getObject(1) + "|" + rs.getDate(2) + "|" + rs.getDate(3) + "|" + rs.getBigDecimal(4),
                company.getId());
    }

    private static String row(Contract contract, String competence, String due, String amount) {
        return contract.getId() + "|" + competence + "|" + due + "|" + amount;
    }

    private Contract contract(Company company, BusinessPartner partner, String description, LocalDate start,
            LocalDate end, int period, int day, boolean nextMonth, String amount) {
        return contract(company, partner, description, start, end, period, day, nextMonth, amount, true);
    }

    private Contract contract(Company company, BusinessPartner partner, String description, LocalDate start,
            LocalDate end, int period, int day, boolean nextMonth, String amount, boolean active) {
        return contracts.saveAndFlush(new Contract(company, partner, new ContractValues(
                ContractDirection.INCOME, description, start, end, day, new BigDecimal(amount), active, period, nextMonth)));
    }

    private static ContractRequest request(BusinessPartner partner, String description, LocalDate start, LocalDate end,
            int period, int day, boolean nextMonth, String amount, boolean active, Long version) {
        return new ContractRequest(partner.getId(), ContractDirection.INCOME, description, start, end, day, amount,
                active, version, period, nextMonth);
    }

    private UserAccount account(String label) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic Billing " + label, UUID.randomUUID() + "@example.invalid", "hash"));
    }

    private void grant(UserAccount account, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                account, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private BusinessPartner partner(Company company, String document, String name) {
        return partners.saveAndFlush(new BusinessPartner(company, new BusinessPartnerProfile(
                PartnerPersonType.LEGAL_ENTITY, document, name, name, PartnerRole.BOTH,
                "", "", "", "São Paulo", "SP", "", "", "", "", "", "3550308", "", "", "", true)));
    }
}
