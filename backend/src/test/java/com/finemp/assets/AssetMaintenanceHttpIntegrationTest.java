package com.finemp.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.*;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.security.UserAccountPrincipal;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AssetMaintenanceHttpIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired CompanyRepository companies;
    @Autowired CompanyAccessGrantRepository grants;
    @Autowired JdbcTemplate jdbc;

    @Test
    void viewerReadsHistoryButCannotCreateAndCannotCrossCompany() throws Exception {
        var manager = actor("maintenance-manager@example.invalid");
        var viewer = actor("maintenance-viewer@example.invalid");
        var company = company("Synthetic Maintenance", "50505050000107");
        var foreign = company("Synthetic Maintenance Foreign", "50505050000298");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);
        grant(viewer, company, CompanyPermission.ASSET_VIEW);

        UUID assetId = createAsset(manager, company, "MAINT-VIEW", "VEHICLE");

        mvc.perform(get("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(viewer))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2026-02-01", "Troca de óleo", "250.00", 12000, false)))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        foreign.getId(), assetId)
                        .with(user(new UserAccountPrincipal(viewer))))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerCreatesExactMaintenanceAndCanMarkVehicleInMaintenance() throws Exception {
        var manager = actor("maintenance-create@example.invalid");
        var company = company("Synthetic Maintenance Create", "50505050000379");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        UUID assetId = createAsset(manager, company, "MAINT-CREATE", "VEHICLE");
        long assetVersion = assetVersion(assetId);

        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, assetVersion, "2026-02-01",
                                "Revisão preventiva", "250.10", 12000, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maintenanceDate").value("2026-02-01"))
                .andExpect(jsonPath("$.description").value("Revisão preventiva"))
                .andExpect(jsonPath("$.amount").value("250.10"))
                .andExpect(jsonPath("$.odometerKm").value(12000));

        assertThat(jdbc.queryForObject(
                "select status from assets where id=?",
                String.class,
                assetId)).isEqualTo("MAINTENANCE");
        assertThat(jdbc.queryForObject(
                "select amount::text from asset_maintenances where asset_id=?",
                String.class,
                assetId)).isEqualTo("250.10");
    }

    @Test
    void validationRejectsDateBeforeAcquisitionAndOdometerOutsideVehicle() throws Exception {
        var manager = actor("maintenance-invalid@example.invalid");
        var company = company("Synthetic Maintenance Invalid", "50505050000450");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        UUID vehicleId = createAsset(manager, company, "MAINT-DATE", "VEHICLE");
        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), vehicleId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2025-12-31",
                                "Data inválida", null, null, false)))
                .andExpect(status().isBadRequest());

        UUID itId = createAsset(manager, company, "MAINT-IT", "IT");
        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), itId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2026-02-01",
                                "Limpeza interna", "0.00", 100, false)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateRequiresFreshMaintenanceVersion() throws Exception {
        var manager = actor("maintenance-update@example.invalid");
        var company = company("Synthetic Maintenance Update", "50505050000530");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        UUID assetId = createAsset(manager, company, "MAINT-UPD", "VEHICLE");

        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2026-02-01",
                                "Primeira revisão", "100.00", 1000, false)))
                .andExpect(status().isCreated());

        UUID maintenanceId = jdbc.queryForObject(
                "select id from asset_maintenances where asset_id=?",
                UUID.class,
                assetId);
        long version = jdbc.queryForObject(
                "select version from asset_maintenances where id=?",
                Long.class,
                maintenanceId);

        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}/maintenances/{maintenanceId}",
                        company.getId(), assetId, maintenanceId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(version, null, "2026-02-02",
                                "Revisão atualizada", "120.00", 1100, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Revisão atualizada"));

        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}/maintenances/{maintenanceId}",
                        company.getId(), assetId, maintenanceId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(version, null, "2026-02-03",
                                "Versão obsoleta", "130.00", 1200, false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_STALE_VERSION"));
    }

    @Test
    void assetAcquisitionCannotMovePastExistingMaintenance() throws Exception {
        var manager = actor("maintenance-acquisition-guard@example.invalid");
        var company = company("Synthetic Maintenance Acquisition", "50505050000700");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        UUID assetId = createAsset(manager, company, "MAINT-DATE-GUARD", "VEHICLE");

        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2026-02-01",
                                "Revisão histórica", "80.00", 1400, false)))
                .andExpect(status().isCreated());

        long assetVersion = assetVersion(assetId);
        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetUpdateWithAcquisition(
                                "MAINT-DATE-GUARD", "VEHICLE", "2026-03-01", assetVersion)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_MAINTENANCE_DATE_CONFLICT"));

        assertThat(jdbc.queryForObject(
                "select acquisition_date::text from assets where id=?",
                String.class,
                assetId)).isEqualTo("2026-01-10");
    }

    @Test
    void historicalOdometerRemainsEditableAfterAssetCategoryChanges() throws Exception {
        var manager = actor("maintenance-category-change@example.invalid");
        var company = company("Synthetic Maintenance Category", "50505050000611");
        grant(manager, company, CompanyPermission.ASSET_MANAGE);

        UUID assetId = createAsset(manager, company, "MAINT-CAT", "VEHICLE");

        mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/maintenances",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(null, null, "2026-02-01",
                                "Revisão com km", "90.00", 1500, false)))
                .andExpect(status().isCreated());

        long currentAssetVersion = assetVersion(assetId);
        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}",
                        company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetUpdate("MAINT-CAT", "IT", currentAssetVersion)))
                .andExpect(status().isOk());

        UUID maintenanceId = jdbc.queryForObject(
                "select id from asset_maintenances where asset_id=?",
                UUID.class,
                assetId);
        long maintenanceVersion = jdbc.queryForObject(
                "select version from asset_maintenances where id=?",
                Long.class,
                maintenanceId);

        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}/maintenances/{maintenanceId}",
                        company.getId(), assetId, maintenanceId)
                        .with(user(new UserAccountPrincipal(manager))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request(maintenanceVersion, null, "2026-02-01",
                                "Descrição corrigida", "90.00", 1500, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Descrição corrigida"))
                .andExpect(jsonPath("$.odometerKm").value(1500));
    }

    private UUID createAsset(
            UserAccount actor,
            Company company,
            String tag,
            String category) throws Exception {
        mvc.perform(post("/api/companies/{companyId}/assets", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(asset(tag, category)))
                .andExpect(status().isCreated());

        return jdbc.queryForObject(
                "select id from assets where company_id=? and asset_tag=?",
                UUID.class,
                company.getId(),
                tag);
    }

    private long assetVersion(UUID assetId) {
        return jdbc.queryForObject(
                "select version from assets where id=?",
                Long.class,
                assetId);
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Maintenance User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private void grant(UserAccount actor, Company company, CompanyPermission permission) {
        grants.saveAndFlush(new CompanyAccessGrant(
                actor,
                company,
                CompanyAccessRole.CUSTOM,
                CostCenterScope.ALL,
                Set.of(permission)));
    }

    private static String request(
            Long expectedVersion,
            Long expectedAssetVersion,
            String date,
            String description,
            String amount,
            Integer odometerKm,
            boolean markAssetInMaintenance) {
        return """
                {
                  "expectedVersion":%s,
                  "expectedAssetVersion":%s,
                  "maintenanceDate":"%s",
                  "description":"%s",
                  "amount":%s,
                  "odometerKm":%s,
                  "markAssetInMaintenance":%s
                }
                """.formatted(
                json(expectedVersion),
                json(expectedAssetVersion),
                date,
                description,
                amount == null ? "null" : "\"" + amount + "\"",
                json(odometerKm),
                markAssetInMaintenance);
    }

    private static String assetUpdateWithAcquisition(
            String tag,
            String category,
            String acquisitionDate,
            long expectedVersion) {
        return """
                {
                  "assetTag":"%s",
                  "description":"Bem para manutenção",
                  "category":"%s",
                  "acquisitionDate":"%s",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true,
                  "status":"IN_USE",
                  "expectedVersion":%d
                }
                """.formatted(tag, category, acquisitionDate, expectedVersion);
    }

    private static String assetUpdate(String tag, String category, long expectedVersion) {
        return """
                {
                  "assetTag":"%s",
                  "description":"Bem para manutenção",
                  "category":"%s",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true,
                  "status":"IN_USE",
                  "expectedVersion":%d
                }
                """.formatted(tag, category, expectedVersion);
    }

    private static String asset(String tag, String category) {
        return """
                {
                  "assetTag":"%s",
                  "description":"Bem para manutenção",
                  "category":"%s",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true,
                  "status":"IN_USE",
                  "expectedVersion":null
                }
                """.formatted(tag, category);
    }

    private static String json(Object value) {
        return value == null ? "null" : value.toString();
    }
}
