package com.finemp.finance.center;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(prefix="finemp.finance.catalog", name="enabled", havingValue="true")
@Transactional(readOnly = true)
public class ResultCenterImportService {

    private final ResultCenterRepository centers;
    private final ResultCenterService centerService;
    private final CompanyPermissionAuthorizationService permissions;

    public ResultCenterImportService(
            ResultCenterRepository centers,
            ResultCenterService centerService,
            CompanyPermissionAuthorizationService permissions) {
        this.centers = centers;
        this.centerService = centerService;
        this.permissions = permissions;
    }

    public ResultCenterImportPreview preview(
            UUID actor,
            UUID companyId,
            ResultCenterImportRequest request) {
        requireManage(actor, companyId);
        return inspect(companyId, request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ResultCenterImportApplyResult apply(
            UUID actor,
            UUID companyId,
            ResultCenterImportRequest request) {
        requireManage(actor, companyId);
        ResultCenterImportPreview preview = inspect(companyId, request);

        if (preview.invalid() > 0) {
            throw invalid();
        }

        int created = 0;
        int alreadyExists = 0;

        for (int index = 0; index < request.rows().size(); index++) {
            ResultCenterImportStatus status = preview.rows().get(index).status();
            if (status == ResultCenterImportStatus.ALREADY_EXISTS) {
                alreadyExists++;
                continue;
            }
            if (status != ResultCenterImportStatus.READY) {
                throw invalid();
            }

            ResultCenterImportRow row = request.rows().get(index);
            centerService.create(
                    actor,
                    companyId,
                    new ResultCenterCreateRequest(
                            row.code(),
                            row.name(),
                            ResultCenterType.parse(row.type())));
            created++;
        }

        return new ResultCenterImportApplyResult(created, alreadyExists);
    }

    private ResultCenterImportPreview inspect(
            UUID companyId,
            ResultCenterImportRequest request) {
        if (request == null
                || request.rows() == null
                || request.rows().isEmpty()
                || request.rows().size() > 500) {
            throw invalid();
        }

        var parsedCodes = new ArrayList<ResultCenterCode>(request.rows().size());
        var baseStatuses = new ArrayList<ResultCenterImportStatus>(request.rows().size());
        Map<String, Integer> counts = new HashMap<>();

        for (ResultCenterImportRow row : request.rows()) {
            ResultCenterCode parsed = null;
            ResultCenterImportStatus status = ResultCenterImportStatus.READY;

            try {
                if (row == null
                        || row.name() == null
                        || row.name().trim().length() < 2
                        || row.name().length() > 80) {
                    throw invalid();
                }
                ResultCenterType parsedType = ResultCenterType.parse(row.type());
                if (parsedType == null) throw invalid();
                parsed = new ResultCenterCode(row.code());
                counts.merge(parsed.value(), 1, Integer::sum);
            } catch (IllegalArgumentException exception) {
                status = ResultCenterImportStatus.INVALID_ROW;
            }

            parsedCodes.add(parsed);
            baseStatuses.add(status);
        }

        Set<String> availableParents = new HashSet<>();
        int ready = 0;
        int existing = 0;
        int invalidCount = 0;
        var rows = new ArrayList<ResultCenterImportPreview.Row>(request.rows().size());

        for (int index = 0; index < request.rows().size(); index++) {
            ResultCenterImportRow row = request.rows().get(index);
            ResultCenterCode code = parsedCodes.get(index);
            ResultCenterImportStatus status = baseStatuses.get(index);

            if (status == ResultCenterImportStatus.READY
                    && counts.getOrDefault(code.value(), 0) > 1) {
                status = ResultCenterImportStatus.DUPLICATE_CODE;
            } else if (status == ResultCenterImportStatus.READY
                    && centers.existsByCompanyIdAndCode(companyId, code.value())) {
                status = ResultCenterImportStatus.ALREADY_EXISTS;
            } else if (status == ResultCenterImportStatus.READY
                    && code.parentCode() != null
                    && !centers.existsByCompanyIdAndCode(companyId, code.parentCode())
                    && !availableParents.contains(code.parentCode())) {
                status = ResultCenterImportStatus.PARENT_NOT_READY;
            }

            if (status == ResultCenterImportStatus.READY
                    || status == ResultCenterImportStatus.ALREADY_EXISTS) {
                availableParents.add(code.value());
            }

            switch (status) {
                case READY -> ready++;
                case ALREADY_EXISTS -> existing++;
                default -> invalidCount++;
            }

            rows.add(new ResultCenterImportPreview.Row(
                    index + 2,
                    code == null ? safe(row == null ? null : row.code()) : code.value(),
                    safe(row == null ? null : row.name()),
                    status));
        }

        return new ResultCenterImportPreview(
                ready,
                existing,
                invalidCount,
                java.util.List.copyOf(rows));
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(
                        actor,
                        companyId,
                        CompanyPermission.RESULT_CENTER_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static String safe(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() <= 120 ? trimmed : trimmed.substring(0, 120);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Importação de centros de resultado inválida.");
    }
}
