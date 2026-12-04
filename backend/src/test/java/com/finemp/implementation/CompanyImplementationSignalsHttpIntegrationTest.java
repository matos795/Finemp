package com.finemp.implementation;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.category.*;
import com.finemp.security.UserAccountPrincipal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class CompanyImplementationSignalsHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired FinancialCategoryRepository categories;

    @Test
    void returnsNoneOnlyForReadableModulesAndNoAccessForTheOthers() throws Exception {
        var actor = account("signals-reader");
        var company = company("Synthetic Signals", "71717171000114");
        grant(actor, company, CompanyPermission.FINANCIAL_CATEGORY_VIEW);

        mvc.perform(get("/api/companies/{companyId}/implementation/signals", company.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialCategories").value("NONE"))
                .andExpect(jsonPath("$.bankAccounts").value("NO_ACCESS"))
                .andExpect(jsonPath("$.resultCenters").value("NO_ACCESS"))
                .andExpect(jsonPath("$.inventoryProducts").value("NO_ACCESS"))
                .andExpect(jsonPath("$.assets").value("NO_ACCESS"));
    }

    @Test
    void availableMeansThereIsAFactInTheSameCompanyOnly() throws Exception {
        var actor = account("signals-scope");
        var owned = company("Synthetic Signals Owned", "71717171000203");
        var foreign = company("Synthetic Signals Foreign", "71717171000386");
        grant(actor, owned, CompanyPermission.FINANCIAL_CATEGORY_VIEW);

        categories.saveAndFlush(FinancialCategory.group(
                foreign,
                FinancialDirection.INCOME,
                1,
                "Receitas estrangeiras"));

        mvc.perform(get("/api/companies/{companyId}/implementation/signals", owned.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialCategories").value("NONE"));

        categories.saveAndFlush(FinancialCategory.group(
                owned,
                FinancialDirection.INCOME,
                1,
                "Receitas próprias"));

        mvc.perform(get("/api/companies/{companyId}/implementation/signals", owned.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialCategories").value("AVAILABLE"));
    }

    @Test
    void aGrantedEmptyModuleIsNoneInsteadOfBeingTreatedAsAUniversalBlocker() throws Exception {
        var actor = account("signals-optional");
        var company = company("Synthetic Signals Optional", "71717171000467");
        grant(actor, company, CompanyPermission.INVENTORY_VIEW);
        grant(actor, company, CompanyPermission.ASSET_VIEW);

        mvc.perform(get("/api/companies/{companyId}/implementation/signals", company.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventoryProducts").value("NONE"))
                .andExpect(jsonPath("$.assets").value("NONE"))
                .andExpect(jsonPath("$.financialCategories").value("NO_ACCESS"));
    }

    @Test
    void noGrantToTheCompanyDoesNotLeakWhetherItHasRecords() throws Exception {
        var actor = account("signals-no-grant");
        var foreign = company("Synthetic Signals Hidden", "71717171000548");

        categories.saveAndFlush(FinancialCategory.group(
                foreign,
                FinancialDirection.INCOME,
                1,
                "Receitas ocultas"));

        mvc.perform(get("/api/companies/{companyId}/implementation/signals", foreign.getId())
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.financialCategories").value("NO_ACCESS"))
                .andExpect(jsonPath("$.bankAccounts").value("NO_ACCESS"))
                .andExpect(jsonPath("$.inventoryProducts").value("NO_ACCESS"));
    }

    private UserAccount account(String label) {
        return users.saveAndFlush(new UserAccount(
                "Synthetic " + label,
                label + "-" + UUID.randomUUID() + "@example.invalid",
                "synthetic-existing-hash",
                Set.of()));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount user, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                user,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }
}
