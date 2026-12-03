package com.finemp.accounting.sync.schedule;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.accounting.source.*;
import com.finemp.company.*;
import com.finemp.security.UserAccountPrincipal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AccountingSyncScheduleHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private AccountingSourceRepository sources;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private JdbcTemplate jdbc;

    private UserAccount actor;
    private Company company;
    private AccountingSource source;
    private CompanyAccessGrant grant;

    @BeforeEach
    void prepare() {
        actor = users.saveAndFlush(new UserAccount(
                "Synthetic Schedule Actor",
                UUID.randomUUID() + "@example.invalid",
                "hash"));
        company = companies.saveAndFlush(new Company(
                "Synthetic Schedule Company",
                "45454545000145"));
        source = sources.saveAndFlush(new AccountingSource(
                company,
                AccountingSourceType.QUESTOR,
                "synthetic-schedule",
                true));
        grant = grants.saveAndFlush(new CompanyAccessGrant(
                actor,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(CompanyPermission.QUESTOR_SYNC)));
    }

    @Test
    void absentScheduleIsExplicitAndValidPutCreatesVersionedConfiguration() throws Exception {
        mvc.perform(get(route(source))
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.windowStrategy").value("CURRENT_MONTH_TO_TODAY"))
                .andExpect(jsonPath("$.version").doesNotExist());

        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.localTime").value("20:00"))
                .andExpect(jsonPath("$.zoneId").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.nextRunAt").isNotEmpty())
                .andExpect(jsonPath("$.lastEnqueuedAt").doesNotExist())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void putRequiresCsrfAndFreshQuestorPermissionForThisSource() throws Exception {
        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isForbidden());

        jdbc.update(
                "DELETE FROM company_access_grant_permissions WHERE company_access_grant_id = ? AND permission = 'QUESTOR_SYNC'",
                grant.getId());

        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void staleVersionAndInvalidTimezoneAreRejected() throws Exception {
        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(false, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "21:00", "America/Sao_Paulo", 0L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "22:00", "America/Sao_Paulo", 0L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        mvc.perform(put(route(source))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "20:00", "Not/AZone", 1L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SYNC_SCHEDULE"));
    }

    @Test
    void foreignFileImportAndInactiveSourcesCannotBeScheduled() throws Exception {
        Company foreignCompany = companies.saveAndFlush(new Company(
                "Synthetic Foreign Schedule",
                "56565656000156"));
        AccountingSource foreign = sources.saveAndFlush(new AccountingSource(
                foreignCompany,
                AccountingSourceType.QUESTOR,
                "foreign",
                true));

        mvc.perform(get(route(foreign))
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isForbidden());

        AccountingSource file = sources.saveAndFlush(new AccountingSource(
                company,
                AccountingSourceType.FILE_IMPORT,
                null,
                true));
        mvc.perform(put(route(file))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(false, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isBadRequest());

        AccountingSource inactive = sources.saveAndFlush(new AccountingSource(
                company,
                AccountingSourceType.QUESTOR,
                "inactive",
                false));
        mvc.perform(put(route(inactive))
                        .with(user(new UserAccountPrincipal(actor)))
                        .with(csrf())
                        .contentType(APPLICATION_JSON)
                        .content(payload(true, "20:00", "America/Sao_Paulo", null)))
                .andExpect(status().isBadRequest());
    }

    private static String route(AccountingSource source) {
        return "/api/accounting-sources/" + source.getId() + "/sync-schedule";
    }

    private static String payload(
            boolean enabled,
            String time,
            String zone,
            Long expectedVersion) {
        return """
                {
                  "enabled": %s,
                  "localTime": "%s",
                  "zoneId": "%s",
                  "expectedVersion": %s
                }
                """.formatted(
                enabled,
                time,
                zone,
                expectedVersion == null ? "null" : expectedVersion);
    }
}
