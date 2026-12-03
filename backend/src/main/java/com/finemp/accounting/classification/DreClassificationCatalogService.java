package com.finemp.accounting.classification;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DreClassificationCatalogService {

    private final DreClassificationRepository catalog;
    private final CompanyPermissionAuthorizationService permissions;

    public DreClassificationCatalogService(
            DreClassificationRepository catalog,
            CompanyPermissionAuthorizationService permissions) {
        this.catalog = catalog;
        this.permissions = permissions;
    }

    @Transactional
    public DreClassificationResponse createOrGet(
            UUID actorId,
            UUID companyId,
            DreClassificationCreateRequest request) {

        if (!permissions.hasFreshPermission(
                actorId,
                companyId,
                CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }

        String dre = normalized(request.dreClassification());
        String dreOpen = normalized(request.dreOpenClassification());
        String ebitda = normalized(request.ebitdaClassification());

        var existing = catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                dre, dreOpen, ebitda);

        if (existing.isPresent()) {
            return DreClassificationResponse.from(existing.get());
        }

        catalog.insertIfAbsent(UUID.randomUUID(), dre, dreOpen, ebitda);

        var persisted = catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        dre, dreOpen, ebitda)
                .orElseThrow(() -> new IllegalStateException("DRE classification was not persisted."));

        return DreClassificationResponse.from(persisted);
    }

    private static String normalized(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Invalid DRE classification.");
        }
        String normalized = value.trim();
        if (normalized.isEmpty() || normalized.length() > 255) {
            throw new IllegalArgumentException("Invalid DRE classification.");
        }
        return normalized;
    }
}
