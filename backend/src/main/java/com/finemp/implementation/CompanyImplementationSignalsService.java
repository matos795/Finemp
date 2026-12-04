package com.finemp.implementation;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CompanyImplementationSignalsService {

    private final CompanyPermissionAuthorizationService permissions;
    private final NamedParameterJdbcTemplate jdbc;

    public CompanyImplementationSignalsService(
            CompanyPermissionAuthorizationService permissions,
            NamedParameterJdbcTemplate jdbc) {
        this.permissions = permissions;
        this.jdbc = jdbc;
    }

    public CompanyImplementationSignalsResponse read(UUID actorId, UUID companyId) {
        if (actorId == null || companyId == null) throw new OrganizationAccessDeniedException();

        return new CompanyImplementationSignalsResponse(
                signal(actorId, companyId, "financial_bank_accounts",
                        CompanyPermission.BANK_ACCOUNT_VIEW,
                        CompanyPermission.BANK_ACCOUNT_MANAGE),
                signal(actorId, companyId, "financial_categories",
                        CompanyPermission.FINANCIAL_CATEGORY_VIEW,
                        CompanyPermission.FINANCIAL_CATEGORY_STRUCTURE_MANAGE,
                        CompanyPermission.FINANCIAL_CATEGORY_MANAGE),
                signal(actorId, companyId, "operational_result_centers",
                        CompanyPermission.RESULT_CENTER_VIEW,
                        CompanyPermission.RESULT_CENTER_MANAGE),
                signal(actorId, companyId, "inventory_products",
                        CompanyPermission.INVENTORY_VIEW,
                        CompanyPermission.INVENTORY_MANAGE),
                signal(actorId, companyId, "assets",
                        CompanyPermission.ASSET_VIEW,
                        CompanyPermission.ASSET_MANAGE));
    }

    private ImplementationSignalState signal(
            UUID actorId,
            UUID companyId,
            String table,
            CompanyPermission... acceptedPermissions) {

        boolean canRead = false;
        for (CompanyPermission permission : acceptedPermissions) {
            if (permissions.hasFreshPermission(actorId, companyId, permission)) {
                canRead = true;
                break;
            }
        }
        if (!canRead) return ImplementationSignalState.NO_ACCESS;

        var params = new MapSqlParameterSource("companyId", companyId);
        Boolean exists = jdbc.queryForObject(
                "select exists(select 1 from " + table + " where company_id=:companyId)",
                params,
                Boolean.class);

        return Boolean.TRUE.equals(exists)
                ? ImplementationSignalState.AVAILABLE
                : ImplementationSignalState.NONE;
    }
}
