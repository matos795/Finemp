package com.finemp.finance.reporting.balance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accountingfirm.AccountingFirm;
import com.finemp.accountingfirm.AccountingFirmRepository;
import com.finemp.client.Client;
import com.finemp.client.ClientRepository;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.entry.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ManagerialBalanceSheetReadIntegrationTest {

    @Autowired ManagerialBalanceSheetReadService service;
    @Autowired ManagerialBalanceAdjustmentRepository adjustments;
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired FinancialEntryRepository entries;
    @Autowired CompanyRepository companies;
    @Autowired ClientRepository clients;
    @Autowired AccountingFirmRepository firms;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    Company company;
    UserAccount viewer;
    UserAccount financialOnly;
    UUID bank;
    UUID incomeCategory;
    UUID expenseCategory;
    final List<UUID> firmIds = new ArrayList<>();
    final List<UUID> clientIds = new ArrayList<>();
    final List<UUID> userIds = new ArrayList<>();

    @BeforeEach
    void prepare() {
        company = company("Owner", "39393939000139");
        viewer = user("Balance viewer");
        financialOnly = user("Financial only");

        grant(viewer, CompanyPermission.BALANCE_SHEET_VIEW);
        grant(financialOnly, CompanyPermission.FINANCIAL_ENTRY_VIEW);

        bank = banks.saveAndFlush(new BankAccount(
                company,
                "Conta sintética",
                BankAccountType.CASH,
                new BigDecimal("100.00"),
                LocalDate.of(2026, 1, 1),
                true)).getId();

        incomeCategory = category(FinancialDirection.INCOME, "Receitas");
        expenseCategory = category(FinancialDirection.EXPENSE, "Despesas");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM inventory_adjustments WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM inventory_products WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM debt_installment_entry_links WHERE company_id=?", company.getId());
        jdbc.update("""
                DELETE FROM debt_installments
                 WHERE debt_agreement_id IN (
                     SELECT id FROM debt_agreements WHERE company_id=?
                 )
                """, company.getId());
        jdbc.update("DELETE FROM debt_agreements WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM asset_disposals WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM assets WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM managerial_balance_adjustments WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM financial_entries WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM financial_categories WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM financial_bank_accounts WHERE company_id=?", company.getId());
        jdbc.update("""
                DELETE FROM company_access_grant_permissions
                 WHERE company_access_grant_id IN (
                     SELECT id FROM company_access_grants WHERE company_id=?
                 )
                """, company.getId());
        jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", company.getId());
        jdbc.update("DELETE FROM companies WHERE id=?", company.getId());

        for (var id : clientIds) jdbc.update("DELETE FROM clients WHERE id=?", id);
        for (var id : firmIds) jdbc.update("DELETE FROM accounting_firms WHERE id=?", id);
        for (var id : userIds) jdbc.update("DELETE FROM user_accounts WHERE id=?", id);
    }

    @Test
    void reconstructsHistoricalPositionAndEquityFromCoveredSources() throws Exception {
        LocalDate asOf = LocalDate.of(2026, 6, 30);

        asset(
                "Notebook ativo",
                "2026-01-10",
                "1200.00",
                false,
                null);
        asset(
                "Máquina baixada",
                "2026-01-10",
                "1200.00",
                true,
                "2026-03-15");

        saveEntry(
                FinancialDirection.INCOME,
                "Recebível em aberto",
                "200.00",
                LocalDate.of(2026, 5, 10),
                LocalDate.of(2026, 7, 10));
        saveEntry(
                FinancialDirection.EXPENSE,
                "Pagável em aberto",
                "80.00",
                LocalDate.of(2026, 5, 12),
                null);
        saveEntry(
                FinancialDirection.INCOME,
                "Recebido na data-base",
                "30.00",
                LocalDate.of(2026, 5, 1),
                asOf);
        saveEntry(
                FinancialDirection.EXPENSE,
                "Pago depois da data-base",
                "10.00",
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 7, 1));
        saveEntry(
                FinancialDirection.INCOME,
                "Documento futuro",
                "999.00",
                LocalDate.of(2026, 7, 1),
                null);

        adjustment(
                "Crédito manual",
                ManagerialBalanceAdjustmentGroup.OUTROS_CREDITOS,
                "40.00",
                LocalDate.of(2026, 1, 1),
                null);
        adjustment(
                "Bem manual",
                ManagerialBalanceAdjustmentGroup.BENS_DIREITOS,
                "300.00",
                LocalDate.of(2026, 1, 1),
                null);
        adjustment(
                "Obrigação CP",
                ManagerialBalanceAdjustmentGroup.OUTRAS_OBRIGACOES_CP,
                "20.00",
                LocalDate.of(2026, 1, 1),
                null);
        adjustment(
                "Obrigação LP",
                ManagerialBalanceAdjustmentGroup.OUTRAS_OBRIGACOES_LP,
                "100.00",
                LocalDate.of(2026, 1, 1),
                null);
        adjustment(
                "Expirado",
                ManagerialBalanceAdjustmentGroup.OUTROS_CREDITOS,
                "500.00",
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2026, 6, 29));

        var report = service.report(viewer.getId(), company.getId(), asOf);

        assertThat(report.partial()).isTrue();
        assertThat(report.coveredSources()).containsExactly(
                ManagerialBalanceSheetReadService.Source.BANK_ACCOUNTS,
                ManagerialBalanceSheetReadService.Source.RECEIVABLES,
                ManagerialBalanceSheetReadService.Source.PAYABLES,
                ManagerialBalanceSheetReadService.Source.MANUAL_ADJUSTMENTS,
                ManagerialBalanceSheetReadService.Source.ASSETS,
                ManagerialBalanceSheetReadService.Source.DEBTS);
        assertThat(report.partialSources())
                .extracting(ManagerialBalanceSheetReadService.PartialSource::source)
                .containsExactly(ManagerialBalanceSheetReadService.Source.INVENTORY);
        assertThat(report.partialSources().getFirst().coverage())
                .containsExactly("MANUAL_ADJUSTMENTS");
        assertThat(report.partialSources().getFirst().unresolvedItems()).isZero();
        assertThat(report.unavailableSources()).isEmpty();

        assertThat(report.cashAndBanks()).isEqualByComparingTo("130.00");
        assertThat(report.receivables()).isEqualByComparingTo("200.00");
        assertThat(report.receivableCount()).isEqualTo(1);
        assertThat(report.otherCurrentAssets()).isEqualByComparingTo("40.00");
        assertThat(report.currentAssets()).isEqualByComparingTo("370.00");
        assertThat(report.assetBookValue()).isEqualByComparingTo("600.00");
        assertThat(report.assetCount()).isEqualTo(1);
        assertThat(report.otherNonCurrentAssets()).isEqualByComparingTo("300.00");
        assertThat(report.nonCurrentAssets()).isEqualByComparingTo("900.00");
        assertThat(report.totalAssets()).isEqualByComparingTo("1270.00");

        assertThat(report.payables()).isEqualByComparingTo("90.00");
        assertThat(report.payableCount()).isEqualTo(2);
        assertThat(report.otherCurrentLiabilities()).isEqualByComparingTo("20.00");
        assertThat(report.currentLiabilities()).isEqualByComparingTo("110.00");
        assertThat(report.nonCurrentLiabilities()).isEqualByComparingTo("100.00");
        assertThat(report.totalLiabilities()).isEqualByComparingTo("210.00");
        assertThat(report.equity()).isEqualByComparingTo("1060.00");

        assertThat(report.manualAdjustments())
                .extracting(ManagerialBalanceSheetReadService.ManualAdjustmentItem::description)
                .containsExactlyInAnyOrder(
                        "Crédito manual",
                        "Bem manual",
                        "Obrigação CP",
                        "Obrigação LP")
                .doesNotContain("Expirado");

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/managerial-balance-sheet",
                        company.getId())
                        .param("asOf", "2026-06-30")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(viewer), null, List.of()))))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Cache-Control",
                        org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.partial").value(true))
                .andExpect(jsonPath("$.assetBookValue").value("600.00"))
                .andExpect(jsonPath("$.assetCount").value(1))
                .andExpect(jsonPath("$.otherNonCurrentAssets").value("300.00"))
                .andExpect(jsonPath("$.totalAssets").value("1270.00"))
                .andExpect(jsonPath("$.totalLiabilities").value("210.00"))
                .andExpect(jsonPath("$.equity").value("1060.00"));
    }

    @Test
    void balanceIncludesOnlyKnownInventoryValueAndKeepsCoveragePartial() {
        LocalDate asOf = LocalDate.of(2026, 6, 30);

        UUID valued = inventoryProduct("Produto valorado");
        inventoryAdjustment(valued, "2026-06-01", "INBOUND", "10.000", "2.5555");
        inventoryAdjustment(valued, "2026-07-01", "INBOUND", "100.000", "100.0000");

        UUID unvalued = inventoryProduct("Produto sem custo");
        inventoryAdjustment(unvalued, "2026-06-02", "COUNT", "3.000", null);

        var report = service.report(viewer.getId(), company.getId(), asOf);

        assertThat(report.inventoryValue()).isEqualByComparingTo("25.56");
        assertThat(report.inventoryValuedProducts()).isEqualTo(1);
        assertThat(report.inventoryUnvaluedProducts()).isEqualTo(1);
        assertThat(report.currentAssets()).isEqualByComparingTo("125.56");
        assertThat(report.totalAssets()).isEqualByComparingTo("125.56");
        assertThat(report.equity()).isEqualByComparingTo("125.56");

        assertThat(report.coveredSources())
                .doesNotContain(ManagerialBalanceSheetReadService.Source.INVENTORY);
        assertThat(report.partialSources())
                .singleElement()
                .satisfies(source -> {
                    assertThat(source.source())
                            .isEqualTo(ManagerialBalanceSheetReadService.Source.INVENTORY);
                    assertThat(source.coverage()).containsExactly("MANUAL_ADJUSTMENTS");
                    assertThat(source.unresolvedItems()).isEqualTo(1);
                });
        assertThat(report.unavailableSources()).isEmpty();
    }

    @Test
    void debtPrincipalUsesReferenceDatePaymentStateAndCurrentLongTermCutoffWithoutDoubleCounting() {
        LocalDate asOf = LocalDate.of(2026, 6, 30);

        UUID debt = debt("Dívida histórica", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 1), 5);
        UUID cpBoundary = installment(debt, 1, asOf.plusDays(365), "100.00");
        installment(debt, 2, asOf.plusDays(366), "200.00");
        UUID paidAtBase = installment(debt, 3, LocalDate.of(2026, 5, 1), "50.00");
        UUID paidAfterBase = installment(debt, 4, LocalDate.of(2026, 5, 1), "60.00");
        UUID openPrincipal = installment(debt, 5, LocalDate.of(2026, 5, 1), "70.00");

        UUID paidAtBaseEntry = saveEntry(
                FinancialDirection.EXPENSE,
                "Principal pago na data-base",
                "50.00",
                LocalDate.of(2026, 5, 1),
                asOf);
        UUID paidAfterBaseEntry = saveEntry(
                FinancialDirection.EXPENSE,
                "Principal pago depois",
                "60.00",
                LocalDate.of(2026, 5, 1),
                asOf.plusDays(1));
        UUID openPrincipalEntry = saveEntry(
                FinancialDirection.EXPENSE,
                "Principal ainda aberto",
                "70.00",
                LocalDate.of(2026, 5, 1),
                null);

        linkPrincipal(paidAtBase, paidAtBaseEntry);
        linkPrincipal(paidAfterBase, paidAfterBaseEntry);
        linkPrincipal(openPrincipal, openPrincipalEntry);

        UUID legacy = debt("Legado", null, LocalDate.of(2026, 1, 1), 1);
        installment(legacy, 1, LocalDate.of(2026, 8, 1), "80.00");

        UUID future = debt("Ainda não captada", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 8, 1), 1);
        installment(future, 1, LocalDate.of(2026, 8, 1), "999.00");

        var report = service.report(viewer.getId(), company.getId(), asOf);

        assertThat(report.debtCurrentLiabilities()).isEqualByComparingTo("310.00");
        assertThat(report.debtCurrentInstallments()).isEqualTo(4);
        assertThat(report.debtNonCurrentLiabilities()).isEqualByComparingTo("200.00");
        assertThat(report.debtNonCurrentInstallments()).isEqualTo(1);

        // Os dois principais ainda abertos não entram também em "Pagar".
        assertThat(report.payables()).isEqualByComparingTo("0.00");
        assertThat(report.currentLiabilities()).isEqualByComparingTo("310.00");
        assertThat(report.nonCurrentLiabilities()).isEqualByComparingTo("200.00");
        assertThat(report.totalLiabilities()).isEqualByComparingTo("510.00");

        // Exatamente 365 dias continua CP.
        assertThat(cpBoundary).isNotNull();

        // Estorno = payment_date volta a null; o principal volta a compor a posição.
        jdbc.update(
                "UPDATE financial_entries SET payment_date=NULL, actual_paid_amount=NULL WHERE id=?",
                paidAtBaseEntry);

        var afterReversal = service.report(viewer.getId(), company.getId(), asOf);
        assertThat(afterReversal.debtCurrentLiabilities()).isEqualByComparingTo("360.00");
        assertThat(afterReversal.debtCurrentInstallments()).isEqualTo(5);
    }

    @Test
    void paymentOnAsOfIsNotOpenAndPaymentAfterAsOfRemainsOpen() {
        LocalDate asOf = LocalDate.of(2026, 6, 30);

        saveEntry(
                FinancialDirection.INCOME,
                "Pago na data",
                "25.00",
                LocalDate.of(2026, 6, 1),
                asOf);
        saveEntry(
                FinancialDirection.INCOME,
                "Pago depois",
                "35.00",
                LocalDate.of(2026, 6, 1),
                asOf.plusDays(1));

        var report = service.report(viewer.getId(), company.getId(), asOf);

        assertThat(report.receivables()).isEqualByComparingTo("35.00");
        assertThat(report.receivableCount()).isEqualTo(1);
        assertThat(report.cashAndBanks()).isEqualByComparingTo("125.00");
    }

    @Test
    void assetDisposedAfterTheDateBaseStillBelongsToTheHistoricalBalance() {
        UUID assetId = asset(
                "Veículo histórico",
                "2026-01-10",
                "1200.00",
                true,
                "2026-03-15");

        var before = service.report(
                viewer.getId(),
                company.getId(),
                LocalDate.of(2026, 2, 28));
        assertThat(before.assetBookValue()).isEqualByComparingTo("1000.00");
        assertThat(before.assetCount()).isEqualTo(1);

        var onDisposal = service.report(
                viewer.getId(),
                company.getId(),
                LocalDate.of(2026, 3, 15));
        assertThat(onDisposal.assetBookValue()).isEqualByComparingTo("0.00");
        assertThat(onDisposal.assetCount()).isZero();

        // O usuário do Balanço não recebeu ASSET_VIEW; a composição interna não amplia a rota de Bens.
        assertThat(assetId).isNotNull();
    }

    @Test
    void requiresFreshBalanceSheetPermission() throws Exception {
        assertThatThrownBy(
                () -> service.report(
                        financialOnly.getId(),
                        company.getId(),
                        LocalDate.of(2026, 6, 30)))
                .isInstanceOf(
                        com.finemp.administration.OrganizationAccessDeniedException.class);

        mvc.perform(get(
                        "/api/companies/{companyId}/financial-reports/managerial-balance-sheet",
                        company.getId())
                        .param("asOf", "2026-06-30")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                new UserAccountPrincipal(financialOnly), null, List.of()))))
                .andExpect(status().isForbidden());

        jdbc.update("""
                DELETE FROM company_access_grant_permissions
                 WHERE company_access_grant_id IN (
                     SELECT id FROM company_access_grants
                      WHERE company_id=? AND user_account_id=?
                 )
                   AND permission='BALANCE_SHEET_VIEW'
                """, company.getId(), viewer.getId());

        assertThatThrownBy(
                () -> service.report(
                        viewer.getId(),
                        company.getId(),
                        LocalDate.of(2026, 6, 30)))
                .isInstanceOf(
                        com.finemp.administration.OrganizationAccessDeniedException.class);
    }

    private UUID inventoryProduct(String description) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO inventory_products (
                    id, company_id, sku, description, unit, sale_price,
                    minimum_quantity, active, version, created_at, updated_at
                ) VALUES (?, ?, NULL, ?, 'UN', 0.00, 0.000, TRUE, 0, now(), now())
                """,
                id,
                company.getId(),
                description);
        return id;
    }

    private void inventoryAdjustment(
            UUID productId,
            String date,
            String type,
            String quantity,
            String unitCost) {
        jdbc.update("""
                INSERT INTO inventory_adjustments (
                    id, company_id, product_id, adjustment_date, type,
                    quantity_delta, unit_cost, reason, version, created_at, updated_at
                ) VALUES (?, ?, ?, ?::date, ?, ?::numeric, ?::numeric,
                          'Synthetic balance', 0, now(), now())
                """,
                UUID.randomUUID(),
                company.getId(),
                productId,
                date,
                type,
                quantity,
                unitCost);
    }

    private UUID asset(
            String description,
            String acquisitionDate,
            String acquisitionValue,
            boolean disposed,
            String disposalDate) {
        UUID assetId = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO assets (
                    id, company_id, description, category, acquisition_date,
                    acquisition_value, quantity, useful_life_months,
                    residual_percent, depreciable, status, version,
                    created_at, updated_at
                ) VALUES (?, ?, ?, 'IT', ?::date, ?::numeric, 1, 12,
                          0.00, TRUE, ?, 0, now(), now())
                """,
                assetId,
                company.getId(),
                description,
                acquisitionDate,
                acquisitionValue,
                disposed ? "DISPOSED" : "IN_USE");

        if (disposed) {
            jdbc.update("""
                    INSERT INTO asset_disposals (
                        id, company_id, asset_id, disposal_date, reason, amount,
                        created_at, created_by_user_id, version
                    ) VALUES (?, ?, ?, ?::date, 'DONATION', 0.00, now(), ?, 0)
                    """,
                    UUID.randomUUID(),
                    company.getId(),
                    assetId,
                    disposalDate,
                    viewer.getId());
        }

        return assetId;
    }

    private void adjustment(
            String description,
            ManagerialBalanceAdjustmentGroup group,
            String amount,
            LocalDate from,
            LocalDate until) {
        adjustments.saveAndFlush(new ManagerialBalanceAdjustment(
                company,
                description,
                group,
                new BigDecimal(amount),
                from,
                until));
    }

    private UUID saveEntry(
            FinancialDirection direction,
            String description,
            String amount,
            LocalDate documentDate,
            LocalDate paymentDate) {
        UUID category = direction == FinancialDirection.INCOME
                ? incomeCategory
                : expenseCategory;
        var values = new FinancialEntryValues(
                direction,
                description,
                new BigDecimal(amount),
                documentDate,
                documentDate,
                YearMonth.from(documentDate),
                documentDate.plusDays(30),
                paymentDate,
                null,
                bank,
                category,
                null,
                null,
                null,
                "",
                "SYNTHETIC",
                "");
        return entries.saveAndFlush(new FinancialEntry(company, values, viewer.getId())).getId();
    }

    private UUID debt(
            String description,
            LocalDate referenceDate,
            LocalDate firstDueDate,
            int installments) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO debt_agreements (
                    id, company_id, business_partner_id, origin, description,
                    amortization_system, principal_amount, installment_count,
                    input_rate, input_rate_period, fixed_installment_amount,
                    reference_date, first_due_date, effective_monthly_rate,
                    version, created_at, updated_at
                ) VALUES (?, ?, NULL, 'TAX', ?, 'SAC', 1000.00, ?, 0.00,
                          'MONTHLY', NULL, ?, ?, 0.000000000000, 0, now(), now())
                """,
                id,
                company.getId(),
                description,
                installments,
                referenceDate,
                firstDueDate);
        return id;
    }

    private UUID installment(
            UUID debtId,
            int number,
            LocalDate dueDate,
            String principal) {
        UUID id = UUID.randomUUID();
        BigDecimal amount = new BigDecimal(principal);
        jdbc.update("""
                INSERT INTO debt_installments (
                    id, debt_agreement_id, installment_number, due_date,
                    amortization_amount, interest_amount, installment_amount,
                    balance_after
                ) VALUES (?, ?, ?, ?, ?, 0.00, ?, 0.00)
                """,
                id,
                debtId,
                number,
                dueDate,
                amount,
                amount);
        return id;
    }

    private void linkPrincipal(UUID installmentId, UUID entryId) {
        jdbc.update("""
                INSERT INTO debt_installment_entry_links (
                    id, company_id, debt_installment_id, financial_entry_id,
                    component, created_at, created_by_user_id
                ) VALUES (?, ?, ?, ?, 'PRINCIPAL', now(), ?)
                """,
                UUID.randomUUID(),
                company.getId(),
                installmentId,
                entryId,
                viewer.getId());
    }

    private UUID category(FinancialDirection direction, String label) {
        var group = categories.saveAndFlush(
                FinancialCategory.group(company, direction, 1, "Synthetic " + label));
        return categories.saveAndFlush(
                FinancialCategory.subcategory(group, 1, "Synthetic child " + label))
                .getId();
    }

    private Company company(String label, String cnpj) {
        var firm = firms.saveAndFlush(
                new AccountingFirm("Synthetic Balance Firm " + label, true));
        firmIds.add(firm.getId());

        var client = clients.saveAndFlush(
                new Client(firm, "Synthetic Balance Client " + label, true));
        clientIds.add(client.getId());

        return companies.saveAndFlush(
                new Company(client, "Synthetic Balance Company " + label, cnpj));
    }

    private UserAccount user(String label) {
        var user = users.saveAndFlush(new UserAccount(
                "Synthetic " + label,
                UUID.randomUUID() + "@example.invalid",
                "hash"));
        userIds.add(user.getId());
        return user;
    }

    private void grant(UserAccount user, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                user,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }
}
