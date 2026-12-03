package com.finemp.finance.reporting;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.audit.AccessAuditRecorder;
import com.finemp.company.CompanyRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * #697 — configuração Company-scoped de capital de giro.
 *
 * <p>Espelha a referência executável: PME em dias inteiros 0..3650 (o mesmo teto já aceito pelo ciclo
 * financeiro) e estoque informado em R$ com 2 casas, só considerado "informado" quando maior que zero.
 * Nulo significa "não configurado"; nada é inferido nem convertido em zero.
 */
@Service
public class WorkingCapitalSettingsService {

    static final int MAX_INVENTORY_DAYS = 3650;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999999999.99");

    private final WorkingCapitalSettingsRepository settings;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final AccessAuditRecorder audit;
    private final JsonMapper json = JsonMapper.builder().build();

    public WorkingCapitalSettingsService(
            WorkingCapitalSettingsRepository settings,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            AccessAuditRecorder audit) {
        this.settings = settings;
        this.companies = companies;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Response read(UUID actor, UUID company) {
        requireRead(actor, company);
        return settings.findById(company).map(Response::from).orElseGet(() -> Response.empty(company));
    }

    /** Leitura interna para relatórios que já validaram a permissão de leitura do ator. */
    @Transactional(readOnly = true)
    public Optional<WorkingCapitalSettings> configured(UUID company) {
        return settings.findById(company);
    }

    @Transactional
    public Response update(UUID actor, UUID company, Request request) {
        requireManage(actor, company);
        var days = inventoryDays(request);
        var amount = informedInventoryAmount(request);
        if (request.expectedVersion() != null && request.expectedVersion() < 0) {
            throw invalid();
        }
        companies.findLockedById(company).orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, company);

        var current = settings.findById(company);
        Response before = current.map(Response::from).orElseGet(() -> Response.empty(company));
        if (!Objects.equals(before.version(), request.expectedVersion())) {
            throw new WorkingCapitalSettingsConflictException();
        }
        WorkingCapitalSettings saved;
        if (current.isEmpty()) {
            saved = settings.saveAndFlush(new WorkingCapitalSettings(company, days, amount));
        } else {
            saved = current.orElseThrow();
            saved.replace(days, amount);
            settings.flush();
        }
        var after = Response.from(saved);
        audit.recordWorkingCapitalSettings(
                actor,
                company,
                UUID.randomUUID(),
                state(before),
                state(after),
                Set.of(CompanyPermission.FINANCIAL_ENTRY_MANAGE));
        return after;
    }

    private String state(Response response) {
        var state = new LinkedHashMap<String, Object>();
        state.put("inventoryDays", response.inventoryDays());
        state.put("informedInventoryAmount", response.informedInventoryAmount() == null
                ? null : response.informedInventoryAmount().toPlainString());
        state.put("version", response.version());
        return json.writeValueAsString(state);
    }

    private static Integer inventoryDays(Request request) {
        var value = request.inventoryDays();
        if (value == null) {
            return null;
        }
        if (value.signum() < 0
                || value.compareTo(BigDecimal.valueOf(MAX_INVENTORY_DAYS)) > 0
                || value.stripTrailingZeros().scale() > 0) {
            throw invalid();
        }
        return value.intValueExact();
    }

    private static BigDecimal informedInventoryAmount(Request request) {
        var value = request.informedInventoryAmount();
        if (value == null) {
            return null;
        }
        if (value.signum() <= 0
                || value.compareTo(MAX_AMOUNT) > 0
                || value.stripTrailingZeros().scale() > 2) {
            throw invalid();
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    void requireRead(UUID actor, UUID company) {
        if (actor == null
                || company == null
                || !permissions.hasFreshPermission(actor, company, CompanyPermission.FINANCIAL_ENTRY_VIEW)
                    && !permissions.hasFreshPermission(actor, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID company) {
        if (actor == null
                || company == null
                || !permissions.hasFreshPermission(actor, company, CompanyPermission.FINANCIAL_ENTRY_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Configuração de capital de giro inválida.");
    }

    public record Request(BigDecimal inventoryDays, BigDecimal informedInventoryAmount, Long expectedVersion) {
    }

    public record Response(
            UUID companyId,
            Integer inventoryDays,
            @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal informedInventoryAmount,
            Long version) {
        static Response from(WorkingCapitalSettings row) {
            return new Response(
                    row.getCompanyId(),
                    row.getInventoryDays(),
                    row.getInformedInventoryAmount() == null ? null : row.getInformedInventoryAmount().setScale(2, RoundingMode.UNNECESSARY),
                    row.getVersion());
        }

        static Response empty(UUID company) {
            return new Response(company, null, null, null);
        }
    }
}
