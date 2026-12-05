package com.finemp.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.bank.*;
import com.finemp.finance.category.*;
import com.finemp.finance.partner.*;
import com.finemp.security.UserAccountPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "finemp.finance.entries.enabled=true",
        "finemp.finance.entries.commands.enabled=true"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BillingOccurrenceFinancialEntryIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired BillingOccurrenceService occurrences;
    @Autowired ContractService contracts;
    @Autowired CompanyRepository companies;
    @Autowired UserAccountRepository users;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired BusinessPartnerRepository partners;
    @Autowired BankAccountRepository banks;
    @Autowired FinancialCategoryRepository categories;
    @Autowired JdbcTemplate jdbc;

    Company company;
    UserAccount manager;
    UserAccount contractOnly;
    BusinessPartner client;
    UUID bankId;
    UUID categoryId;

    @BeforeEach
    void prepare() {
        company = companies.saveAndFlush(new Company(
                "Synthetic Billing Link Company",
                "70707070000170"));
        manager = user("manager");
        contractOnly = user("contract-only");
        grant(manager, Set.of(
                CompanyPermission.CONTRACT_MANAGE,
                CompanyPermission.FINANCIAL_ENTRY_MANAGE));
        grant(contractOnly, Set.of(CompanyPermission.CONTRACT_MANAGE));

        client = partners.saveAndFlush(new BusinessPartner(
                company,
                new BusinessPartnerProfile(
                        PartnerPersonType.LEGAL_ENTITY,
                        "12345678000195",
                        "Cliente Sintético Billing Link",
                        "",
                        PartnerRole.BOTH,
                        "", "", "", "", "", "", "", "", "", "", "", "", "", "", true)));

        bankId = banks.saveAndFlush(new BankAccount(
                company,
                "Caixa sintético",
                BankAccountType.CASH,
                BigDecimal.ZERO,
                LocalDate.of(2026, 1, 1),
                true)).getId();

        var group = categories.saveAndFlush(FinancialCategory.group(
                company,
                FinancialDirection.INCOME,
                1,
                "Receitas sintéticas"));
        categoryId = categories.saveAndFlush(FinancialCategory.subcategory(
                group,
                1,
                "Honorários sintéticos")).getId();

        contracts.create(
                manager.getId(),
                company.getId(),
                new ContractRequest(
                        client.getId(),
                        ContractDirection.INCOME,
                        "Honorários congelados",
                        LocalDate.of(2026, 7, 1),
                        null,
                        10,
                        "100.01",
                        true,
                        null,
                        1,
                        false));
        occurrences.generate(manager.getId(), company.getId(), YearMonth.of(2026, 7));
    }

    @AfterEach
    void clean() {
        UUID companyId = company.getId();
        for (var table : java.util.List.of(
                "billing_occurrence_entry_links",
                "financial_entry_events",
                "financial_entry_command_receipts",
                "financial_entry_command_keys",
                "financial_entries",
                "billing_occurrences",
                "contract_adjustments",
                "contracts",
                "financial_bank_accounts",
                "financial_categories",
                "business_partners")) {
            jdbc.update("DELETE FROM " + table + " WHERE company_id=?", companyId);
        }
        jdbc.update("""
                DELETE FROM company_access_grant_permissions
                 WHERE company_access_grant_id IN (
                       SELECT id FROM company_access_grants WHERE company_id=?)
                """, companyId);
        jdbc.update("DELETE FROM company_access_grants WHERE company_id=?", companyId);
        jdbc.update("DELETE FROM companies WHERE id=?", companyId);
        jdbc.update("DELETE FROM user_accounts WHERE id IN (?,?)",
                manager.getId(), contractOnly.getId());
    }

    @Test
    void generatedOccurrenceCreatesOneOpenEntryFromFrozenCommercialFacts() throws Exception {
        UUID occurrenceId = occurrenceId();

        String first = mvc.perform(post(
                        "/api/companies/{companyId}/contracts/billing-occurrences/{occurrenceId}/financial-entry",
                        company.getId(), occurrenceId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("2026-07-02", "2026-07-03")
                                .replace("}", """
                                        ,"amount":"999999.99",
                                        "direction":"EXPENSE",
                                        "dueDate":"2099-12-31",
                                        "businessPartnerId":"00000000-0000-0000-0000-000000000001"
                                        }""")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurrenceId").value(occurrenceId.toString()))
                .andReturn().getResponse().getContentAsString();

        UUID entryId = UUID.fromString(
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(first)
                        .get("financialEntryId").asText());

        var facts = jdbc.queryForMap("""
                SELECT direction, description, nominal_amount::text AS amount,
                       document_date::text AS document_date,
                       entry_date::text AS entry_date,
                       competence::text AS competence,
                       due_date::text AS due_date,
                       payment_date,
                       business_partner_id
                  FROM financial_entries
                 WHERE company_id=? AND id=?
                """, company.getId(), entryId);

        assertThat(facts.get("direction")).isEqualTo("INCOME");
        assertThat(facts.get("description")).isEqualTo("Honorários congelados");
        assertThat(facts.get("amount")).isEqualTo("100.01");
        assertThat(facts.get("document_date")).isEqualTo("2026-07-02");
        assertThat(facts.get("entry_date")).isEqualTo("2026-07-03");
        assertThat(facts.get("competence")).isEqualTo("2026-07-01");
        assertThat(facts.get("due_date")).isEqualTo("2026-07-10");
        assertThat(facts.get("payment_date")).isNull();
        assertThat(facts.get("business_partner_id")).isEqualTo(client.getId());

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE financial_entries SET nominal_amount=999.99 WHERE company_id=? AND id=?",
                company.getId(),
                entryId))
                .hasMessageContaining("fatos comerciais");

        assertThat(jdbc.queryForObject(
                "SELECT nominal_amount::text FROM financial_entries WHERE company_id=? AND id=?",
                String.class,
                company.getId(),
                entryId)).isEqualTo("100.01");

        mvc.perform(post(
                        "/api/companies/{companyId}/contracts/billing-occurrences/{occurrenceId}/financial-entry",
                        company.getId(), occurrenceId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("2026-07-20", "2026-07-21")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.financialEntryId").value(entryId.toString()));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM financial_entries WHERE company_id=?",
                Integer.class,
                company.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM billing_occurrence_entry_links WHERE company_id=?",
                Integer.class,
                company.getId())).isEqualTo(1);

        mvc.perform(get("/api/companies/{companyId}/contracts/billing-occurrences", company.getId())
                        .with(user(new UserAccountPrincipal(manager)))
                        .param("competence", "2026-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts.items[0].financialEntryLinked").value(true));
    }

    @Test
    void bothContractAndFinancialManageAreRequired() throws Exception {
        mvc.perform(post(
                        "/api/companies/{companyId}/contracts/billing-occurrences/{occurrenceId}/financial-entry",
                        company.getId(), occurrenceId())
                        .with(user(new UserAccountPrincipal(contractOnly))).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request("2026-07-01", "2026-07-01")))
                .andExpect(status().isForbidden());

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM financial_entries WHERE company_id=?",
                Integer.class,
                company.getId())).isZero();
    }

    @Test
    void requiredFinancialMetadataIsNeverInvented() throws Exception {
        mvc.perform(post(
                        "/api/companies/{companyId}/contracts/billing-occurrences/{occurrenceId}/financial-entry",
                        company.getId(), occurrenceId())
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documentDate":null,
                                  "entryDate":"2026-07-01",
                                  "bankAccountId":null,
                                  "categoryId":null
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM financial_entries WHERE company_id=?",
                Integer.class,
                company.getId())).isZero();
    }

    private UUID occurrenceId() {
        return jdbc.queryForObject(
                "SELECT id FROM billing_occurrences WHERE company_id=? AND competence='2026-07-01'",
                UUID.class,
                company.getId());
    }

    private String request(String documentDate, String entryDate) {
        return """
                {
                  "documentDate":"%s",
                  "entryDate":"%s",
                  "bankAccountId":"%s",
                  "categoryId":"%s",
                  "resultCenterId":null,
                  "paymentMethod":"",
                  "documentNumber":"",
                  "notes":"Criado a partir da cobrança sintética"
                }
                """.formatted(documentDate, entryDate, bankId, categoryId);
    }

    private UserAccount user(String suffix) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic Billing Link " + suffix,
                UUID.randomUUID() + "@example.invalid",
                "hash"));
    }

    private void grant(UserAccount actor, Set<CompanyPermission> permissions) {
        grants.saveAndFlush(new CompanyAccessGrant(
                actor,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                permissions));
    }
}
