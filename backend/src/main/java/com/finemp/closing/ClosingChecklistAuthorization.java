package com.finemp.closing;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ClosingChecklistAuthorization {

    private final CompanyPermissionAuthorizationService permissions;

    public ClosingChecklistAuthorization(
            CompanyPermissionAuthorizationService permissions) {
        this.permissions = permissions;
    }

    public void requireRead(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLOSING_CHECKLIST_VIEW)
                && !permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLOSING_CHECKLIST_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    public void requireManage(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLOSING_CHECKLIST_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }
}
