package com.finemp.accounting.classification;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DreClassificationCatalogService {

    private final DreClassificationRepository catalog;
    private final AccountingAccountClassificationRepository classificationLinks;
    private final CompanyPermissionAuthorizationService permissions;

    public DreClassificationCatalogService(
            DreClassificationRepository catalog,
            AccountingAccountClassificationRepository classificationLinks,
            CompanyPermissionAuthorizationService permissions) {
        this.catalog = catalog;
        this.classificationLinks = classificationLinks;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<DreClassificationResponse> list(
            UUID actorId,
            UUID companyId,
            Boolean active) {
        requireRead(actorId, companyId);
        var items = active == null
                ? catalog.findAllByOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc()
                : catalog.findAllByActiveOrderByDreClassificationAscDreOpenClassificationAscEbitdaClassificationAsc(active);
        return items.stream().map(DreClassificationResponse::from).toList();
    }

    @Transactional
    public DreClassificationResponse createOrGet(
            UUID actorId,
            UUID companyId,
            DreClassificationCreateRequest request) {
        requireManage(actorId, companyId);

        String dre = normalized(request.dreClassification());
        String dreOpen = normalized(request.dreOpenClassification());
        String ebitda = normalized(request.ebitdaClassification());

        var existing = catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                dre, dreOpen, ebitda);

        if (existing.isPresent()) {
            var classification = existing.get();
            if (!classification.isActive()) {
                classification.activate();
                catalog.flush();
            }
            return DreClassificationResponse.from(classification);
        }

        catalog.insertIfAbsent(UUID.randomUUID(), dre, dreOpen, ebitda);

        var persisted = catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(
                        dre, dreOpen, ebitda)
                .orElseThrow(() -> new IllegalStateException("DRE classification was not persisted."));

        if (!persisted.isActive()) {
            persisted.activate();
            catalog.flush();
        }
        return DreClassificationResponse.from(persisted);
    }

    @Transactional
    public DreClassificationResponse update(
            UUID actorId,
            UUID companyId,
            UUID classificationId,
            DreClassificationUpdateRequest request) {
        requireManage(actorId, companyId);
        var classification = catalog.findByIdForUpdate(classificationId)
                .orElseThrow(() -> new DreClassificationNotFoundException(classificationId));
        requireVersion(classification, request.expectedVersion());

        String dre = normalized(request.dreClassification());
        String dreOpen = normalized(request.dreOpenClassification());
        String ebitda = normalized(request.ebitdaClassification());

        catalog.findByDreClassificationAndDreOpenClassificationAndEbitdaClassification(dre, dreOpen, ebitda)
                .filter(other -> !other.getId().equals(classificationId))
                .ifPresent(other -> {
                    throw new IllegalArgumentException("DRE classification already exists.");
                });

        classification.replace(dre, dreOpen, ebitda);

        var linkedAccounts = classificationLinks.findAllByClassificationId(classificationId);
        linkedAccounts.forEach(link -> link.reclassify(classification));

        catalog.flush();
        if (!linkedAccounts.isEmpty()) {
            classificationLinks.flush();
        }
        return DreClassificationResponse.from(classification);
    }

    @Transactional
    public DreClassificationResponse setActive(
            UUID actorId,
            UUID companyId,
            UUID classificationId,
            long expectedVersion,
            boolean active) {
        requireManage(actorId, companyId);
        var classification = catalog.findByIdForUpdate(classificationId)
                .orElseThrow(() -> new DreClassificationNotFoundException(classificationId));
        requireVersion(classification, expectedVersion);
        if (active) classification.activate(); else classification.deactivate();
        catalog.flush();
        return DreClassificationResponse.from(classification);
    }

    private void requireRead(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_VIEW)
                && !permissions.hasFreshPermission(actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actorId, UUID companyId) {
        if (!permissions.hasFreshPermission(actorId, companyId, CompanyPermission.ACCOUNT_CLASSIFICATION_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static void requireVersion(DreClassification classification, long expectedVersion) {
        if (expectedVersion < 0 || classification.getVersion() != expectedVersion) {
            throw new DreClassificationConflictException(
                    DreClassificationConflictException.Reason.STALE_VERSION);
        }
    }

    private static String normalized(String value) {
        if (value == null) throw new IllegalArgumentException("Invalid DRE classification.");
        String normalized = value.trim();
        if (normalized.isEmpty() || normalized.length() > 255) {
            throw new IllegalArgumentException("Invalid DRE classification.");
        }
        return normalized;
    }
}
