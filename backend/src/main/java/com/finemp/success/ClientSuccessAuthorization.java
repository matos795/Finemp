package com.finemp.success;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ClientSuccessAuthorization {

    private final CompanyPermissionAuthorizationService permissions;

    public ClientSuccessAuthorization(CompanyPermissionAuthorizationService permissions) {
        this.permissions = permissions;
    }

    public void requireRead(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLIENT_SUCCESS_VIEW)
                && !permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLIENT_SUCCESS_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    public void requireManage(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.CLIENT_SUCCESS_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }
}
