package com.finemp.assets;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AssetImportService {

    private static final int MAX_ROWS = 1000;

    private final AssetRepository assets;
    private final AssetService assetService;
    private final CompanyPermissionAuthorizationService permissions;

    public AssetImportService(
            AssetRepository assets,
            AssetService assetService,
            CompanyPermissionAuthorizationService permissions) {
        this.assets = assets;
        this.assetService = assetService;
        this.permissions = permissions;
    }

    public AssetImportPreview preview(
            UUID actor,
            UUID companyId,
            AssetImportRequest request) {
        requireRead(actor, companyId);
        return inspect(companyId, request);
    }

    public AssetImportApplyResult apply(
            UUID actor,
            UUID companyId,
            AssetImportRequest request) {
        requireManage(actor, companyId);
        AssetImportPreview preview = inspect(companyId, request);
        if (preview.invalid() > 0) throw invalid();

        int created = 0;
        int alreadyExists = 0;

        for (int index = 0; index < request.rows().size(); index++) {
            AssetImportStatus status = preview.rows().get(index).status();
            if (status == AssetImportStatus.ALREADY_EXISTS) {
                alreadyExists++;
                continue;
            }
            if (status != AssetImportStatus.READY) throw invalid();

            AssetImportRow row = request.rows().get(index);
            try {
                assetService.create(actor, companyId, row.toRequest());
                created++;
            } catch (AssetConflictException exception) {
                if (exception.reason() == AssetConflictException.Reason.DUPLICATE_TAG) {
                    alreadyExists++;
                    continue;
                }
                throw exception;
            }
        }

        return new AssetImportApplyResult(created, alreadyExists);
    }

    private AssetImportPreview inspect(UUID companyId, AssetImportRequest request) {
        if (request == null
                || request.rows() == null
                || request.rows().isEmpty()
                || request.rows().size() > MAX_ROWS) {
            throw invalid();
        }

        var base = new ArrayList<AssetImportStatus>(request.rows().size());
        var normalizedTags = new ArrayList<String>(request.rows().size());
        Map<String, Integer> counts = new HashMap<>();

        for (AssetImportRow row : request.rows()) {
            AssetImportStatus status = AssetImportStatus.READY;
            String normalizedTag = null;

            if (row == null
                    || row.assetTag() == null
                    || row.assetTag().trim().isEmpty()) {
                status = AssetImportStatus.INVALID_ROW;
            } else {
                normalizedTag = normalizeTag(row.assetTag());
                try {
                    assetService.validateCreateRequest(companyId, row.toRequest());
                } catch (IllegalArgumentException exception) {
                    status = AssetImportStatus.INVALID_ROW;
                }
            }

            base.add(status);
            normalizedTags.add(normalizedTag);
            if (status == AssetImportStatus.READY) {
                counts.merge(normalizedTag, 1, Integer::sum);
            }
        }

        int ready = 0;
        int existing = 0;
        int invalid = 0;
        var rows = new ArrayList<AssetImportPreview.Row>(request.rows().size());

        for (int index = 0; index < request.rows().size(); index++) {
            AssetImportRow row = request.rows().get(index);
            AssetImportStatus status = base.get(index);
            String tag = normalizedTags.get(index);

            if (status == AssetImportStatus.READY
                    && counts.getOrDefault(tag, 0) > 1) {
                status = AssetImportStatus.CONFLICTING_DUPLICATE;
            } else if (status == AssetImportStatus.READY
                    && assets.existsTag(companyId, row.assetTag().trim(), null)) {
                status = AssetImportStatus.ALREADY_EXISTS;
            }

            switch (status) {
                case READY -> ready++;
                case ALREADY_EXISTS -> existing++;
                default -> invalid++;
            }

            rows.add(new AssetImportPreview.Row(
                    index + 2,
                    safe(row == null ? null : row.assetTag(), 30),
                    safe(row == null ? null : row.description(), 150),
                    status));
        }

        return new AssetImportPreview(
                ready,
                existing,
                invalid,
                java.util.List.copyOf(rows));
    }

    private void requireRead(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_VIEW)
                    && !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(actor, companyId, CompanyPermission.ASSET_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static String normalizeTag(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String safe(String value, int max) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Importação de bens inválida.");
    }
}
