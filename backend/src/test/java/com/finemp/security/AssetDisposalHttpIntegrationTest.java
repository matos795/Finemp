package com.finemp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finemp.TestcontainersConfiguration;
import com.finemp.access.CompanyAccessGrant;
import com.finemp.access.CompanyAccessGrantRepository;
import com.finemp.access.CompanyAccessRole;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CostCenterScope;
import com.finemp.access.UserAccount;
import com.finemp.access.UserAccountRepository;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import com.finemp.finance.partner.BusinessPartner;
import com.finemp.finance.partner.BusinessPartnerProfile;
import com.finemp.finance.partner.BusinessPartnerRepository;
import com.finemp.finance.partner.PartnerPersonType;
import com.finemp.finance.partner.PartnerRole;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Baixa/alienação datada de bens (#783). Regras da referência homologada:
 * motivos Venda/Troca/Sucata/Perda/Doação; valor só para venda/troca; data não
 * anterior à aquisição; depreciação inclui o mês da baixa; no próprio dia da
 * baixa o bem já não participa da posição; reversão devolve o bem ao uso.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AssetDisposalHttpIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private CompanyRepository companies;
    @Autowired private CompanyAccessGrantRepository grants;
    @Autowired private BusinessPartnerRepository partners;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void saleIsADatedFactThatCapsDepreciationAndReportsGainOrLoss() throws Exception {
        var actor = actor("asset-disposal-sale@example.invalid");
        var company = company("Synthetic Disposal Sale", "39393939000101");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        var buyer = partner(company, "39393939000280", "Comprador Sintético");
        UUID assetId = createAsset(actor, company);

        dispose(actor, company, assetId, 0, "2026-03-15", "SALE", "\"1000.00\"", buyer.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISPOSED"))
                .andExpect(jsonPath("$.disposal.disposalDate").value("2026-03-15"))
                .andExpect(jsonPath("$.disposal.reason").value("SALE"))
                .andExpect(jsonPath("$.disposal.amount").value("1000.00"))
                .andExpect(jsonPath("$.disposal.buyerPartnerId").value(buyer.getId().toString()))
                // F25: jan, fev e o mês da baixa (mar) depreciam 100,00 cada.
                .andExpect(jsonPath("$.disposal.bookValueAtDisposal").value("900.00"))
                // F26: ganho/perda = valor da baixa − valor contábil na data.
                .andExpect(jsonPath("$.disposal.gainLoss").value("100.00"))
                .andExpect(jsonPath("$.accumulatedDepreciation").value("300.00"))
                .andExpect(jsonPath("$.bookValue").value("900.00"))
                .andExpect(jsonPath("$.version").value(1));

        // Depois da baixa a depreciação para.
        mvc.perform(get("/api/companies/{companyId}/assets/{assetId}", company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accumulatedDepreciation").value("300.00"))
                .andExpect(jsonPath("$.disposal.gainLoss").value("100.00"));
    }

    @Test
    void nonSaleReasonsHaveNoAmountAndProduceALossOfTheBookValue() throws Exception {
        var actor = actor("asset-disposal-scrap@example.invalid");
        var company = company("Synthetic Disposal Scrap", "39393939000373");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        UUID assetId = createAsset(actor, company);

        dispose(actor, company, assetId, 0, "2026-02-01", "SCRAP", "null", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disposal.reason").value("SCRAP"))
                .andExpect(jsonPath("$.disposal.amount").value("0.00"))
                .andExpect(jsonPath("$.disposal.bookValueAtDisposal").value("1000.00"))
                .andExpect(jsonPath("$.disposal.gainLoss").value("-1000.00"));
    }

    @Test
    void historicalPositionUsesTheDisposalDateNotTheCurrentStatus() throws Exception {
        var actor = actor("asset-disposal-history@example.invalid");
        var company = company("Synthetic Disposal History", "39393939000454");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        UUID assetId = createAsset(actor, company);
        dispose(actor, company, assetId, 0, "2026-03-15", "DONATION", "null", null)
                .andExpect(status().isOk());

        // Antes da aquisição o bem não existe.
        summary(actor, company, "2026-01-09")
                .andExpect(jsonPath("$.activeCount").value(0))
                .andExpect(jsonPath("$.bookValue").value("0.00"));
        // Antes da baixa ele participa pelo valor contábil daquela data.
        summary(actor, company, "2026-02-28")
                .andExpect(jsonPath("$.activeCount").value(1))
                .andExpect(jsonPath("$.acquisitionValue").value("1200.00"))
                .andExpect(jsonPath("$.bookValue").value("1000.00"));
        summary(actor, company, "2026-03-14")
                .andExpect(jsonPath("$.activeCount").value(1))
                .andExpect(jsonPath("$.bookValue").value("900.00"));
        // No próprio dia da baixa e depois dele, já não participa.
        summary(actor, company, "2026-03-15")
                .andExpect(jsonPath("$.activeCount").value(0))
                .andExpect(jsonPath("$.bookValue").value("0.00"));
        summary(actor, company, "2026-06-30")
                .andExpect(jsonPath("$.activeCount").value(0));
    }

    @Test
    void invalidDisposalsAreRejectedAndChangeNothing() throws Exception {
        var actor = actor("asset-disposal-invalid@example.invalid");
        var company = company("Synthetic Disposal Invalid", "39393939000535");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        var otherCompany = company("Synthetic Disposal Other", "39393939000616");
        var foreignBuyer = partner(otherCompany, "39393939000794", "Comprador de Outra Empresa");
        UUID assetId = createAsset(actor, company);

        // Venda/troca exigem valor > 0.
        dispose(actor, company, assetId, 0, "2026-03-15", "SALE", "null", null)
                .andExpect(status().isBadRequest());
        dispose(actor, company, assetId, 0, "2026-03-15", "TRADE_IN", "\"0.00\"", null)
                .andExpect(status().isBadRequest());
        // Demais motivos não recebem valor nem comprador.
        dispose(actor, company, assetId, 0, "2026-03-15", "LOSS", "\"10.00\"", null)
                .andExpect(status().isBadRequest());
        // Data anterior à aquisição, valor com escala inválida ou motivo inexistente.
        dispose(actor, company, assetId, 0, "2026-01-09", "SCRAP", "null", null)
                .andExpect(status().isBadRequest());
        dispose(actor, company, assetId, 0, "2026-03-15", "SALE", "\"10.001\"", null)
                .andExpect(status().isBadRequest());
        dispose(actor, company, assetId, 0, "2026-03-15", "THEFT", "null", null)
                .andExpect(status().isBadRequest());
        // Comprador de outra Company não é aceito.
        dispose(actor, company, assetId, 0, "2026-03-15", "SALE", "\"10.00\"", foreignBuyer.getId())
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/companies/{companyId}/assets/{assetId}", company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(jsonPath("$.status").value("IN_USE"))
                .andExpect(jsonPath("$.disposal").doesNotExist())
                .andExpect(jsonPath("$.version").value(0));
        assertThat(disposalRows(assetId)).isZero();
    }

    @Test
    void staleVersionDoubleDisposalAndEditingADisposedAssetConflict() throws Exception {
        var actor = actor("asset-disposal-conflict@example.invalid");
        var company = company("Synthetic Disposal Conflict", "39393939000898");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        UUID assetId = createAsset(actor, company);

        dispose(actor, company, assetId, 5, "2026-03-15", "SCRAP", "null", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_STALE_VERSION"));

        dispose(actor, company, assetId, 0, "2026-03-15", "SCRAP", "null", null)
                .andExpect(status().isOk());
        dispose(actor, company, assetId, 1, "2026-04-15", "SCRAP", "null", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_ALREADY_DISPOSED"));

        // Edição comum não é mecanismo de baixa nem de reversão.
        mvc.perform(put("/api/companies/{companyId}/assets/{assetId}", company.getId(), assetId)
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(1L)))
                .andExpect(status().isConflict());

        reverse(actor, company, assetId, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_STALE_VERSION"));
    }

    @Test
    void reversalReturnsTheAssetToUseAndKeepsTheReversedFactForAudit() throws Exception {
        var actor = actor("asset-disposal-reversal@example.invalid");
        var company = company("Synthetic Disposal Reversal", "39393939000979");
        grant(actor, company, CompanyPermission.ASSET_MANAGE);
        UUID assetId = createAsset(actor, company);

        reverse(actor, company, assetId, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSET_NOT_DISPOSED"));

        dispose(actor, company, assetId, 0, "2026-03-15", "SALE", "\"950.00\"", null)
                .andExpect(status().isOk());
        reverse(actor, company, assetId, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_USE"))
                .andExpect(jsonPath("$.disposal").doesNotExist())
                .andExpect(jsonPath("$.version").value(2));

        assertThat(disposalRows(assetId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_disposals where asset_id = ? and reversed_at is not null"
                        + " and reversed_by_user_id = ?",
                Integer.class, assetId, actor.getId()))
                .isEqualTo(1);

        // Depois da reversão o passado volta a incluir o bem e ele pode ser baixado de novo.
        summary(actor, company, "2026-06-30").andExpect(jsonPath("$.activeCount").value(1));
        dispose(actor, company, assetId, 2, "2026-05-31", "DONATION", "null", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disposal.disposalDate").value("2026-05-31"));
        assertThat(disposalRows(assetId)).isEqualTo(2);
    }

    @Test
    void viewerForeignCompanyAndFreshRevocationFailClosed() throws Exception {
        var manager = actor("asset-disposal-manager@example.invalid");
        var viewer = actor("asset-disposal-viewer@example.invalid");
        var company = company("Synthetic Disposal Scope", "39393939001002");
        var other = company("Synthetic Disposal Foreign", "39393939001193");
        var managerGrant = grant(manager, company, CompanyPermission.ASSET_MANAGE);
        grant(manager, other, CompanyPermission.ASSET_MANAGE);
        grant(viewer, company, CompanyPermission.ASSET_VIEW);
        UUID assetId = createAsset(manager, company);

        dispose(viewer, company, assetId, 0, "2026-03-15", "SCRAP", "null", null)
                .andExpect(status().isForbidden());
        // O bem pertence a outra Company: não é encontrado pelo caminho da outra.
        dispose(manager, other, assetId, 0, "2026-03-15", "SCRAP", "null", null)
                .andExpect(status().isNotFound());

        grants.delete(managerGrant);
        grants.flush();
        dispose(manager, company, assetId, 0, "2026-03-15", "SCRAP", "null", null)
                .andExpect(status().isForbidden());
        assertThat(disposalRows(assetId)).isZero();
    }

    private ResultActions dispose(
            UserAccount actor,
            Company company,
            UUID assetId,
            long expectedVersion,
            String date,
            String reason,
            String amountJson,
            UUID buyerId) throws Exception {
        return mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/disposal", company.getId(), assetId)
                .with(user(new UserAccountPrincipal(actor))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "expectedVersion":%d,
                          "disposalDate":"%s",
                          "reason":"%s",
                          "amount":%s,
                          "buyerPartnerId":%s
                        }
                        """.formatted(
                        expectedVersion,
                        date,
                        reason,
                        amountJson,
                        buyerId == null ? "null" : "\"" + buyerId + "\"")));
    }

    private ResultActions reverse(UserAccount actor, Company company, UUID assetId, long expectedVersion)
            throws Exception {
        return mvc.perform(post("/api/companies/{companyId}/assets/{assetId}/disposal/reversal",
                        company.getId(), assetId)
                .with(user(new UserAccountPrincipal(actor))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":%d}".formatted(expectedVersion)));
    }

    private ResultActions summary(UserAccount actor, Company company, String asOf) throws Exception {
        return mvc.perform(get("/api/companies/{companyId}/assets/summary", company.getId())
                        .param("asOf", asOf)
                        .with(user(new UserAccountPrincipal(actor))))
                .andExpect(status().isOk());
    }

    private UUID createAsset(UserAccount actor, Company company) throws Exception {
        String body = mvc.perform(post("/api/companies/{companyId}/assets", company.getId())
                        .with(user(new UserAccountPrincipal(actor))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var matcher = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
    }

    private Integer disposalRows(UUID assetId) {
        return jdbc.queryForObject(
                "select count(*) from asset_disposals where asset_id = ?", Integer.class, assetId);
    }

    private UserAccount actor(String email) {
        return users.saveAndFlush(new UserAccount("Synthetic Asset Disposal User", email, "hash"));
    }

    private Company company(String name, String taxId) {
        return companies.saveAndFlush(new Company(name, taxId));
    }

    private CompanyAccessGrant grant(UserAccount actor, Company company, CompanyPermission permission) {
        return grants.saveAndFlush(new CompanyAccessGrant(
                actor, company, CompanyAccessRole.CUSTOM, CostCenterScope.ALL, Set.of(permission)));
    }

    private BusinessPartner partner(Company company, String document, String name) {
        return partners.saveAndFlush(new BusinessPartner(
                company,
                new BusinessPartnerProfile(
                        PartnerPersonType.LEGAL_ENTITY,
                        document,
                        name,
                        name,
                        PartnerRole.BOTH,
                        "",
                        "",
                        "",
                        "São Paulo",
                        "SP",
                        "",
                        "",
                        "",
                        "",
                        "",
                        "3550308",
                        "",
                        "",
                        "",
                        true)));
    }

    /** 1.200,00 em 12 meses, sem residual: 100,00 por mês a partir de jan/2026. */
    private static String assetJson(Long expectedVersion) {
        return """
                {
                  "description":"Notebook sintético",
                  "category":"IT",
                  "acquisitionDate":"2026-01-10",
                  "acquisitionValue":"1200.00",
                  "quantity":1,
                  "usefulLifeMonths":12,
                  "residualPercent":"0.00",
                  "depreciable":true,
                  "status":"IN_USE",
                  "expectedVersion":%s
                }
                """.formatted(expectedVersion == null ? "null" : expectedVersion);
    }
}
