package com.finemp.finance.partner;

import com.finemp.access.CompanyPermission;
import com.finemp.access.CompanyPermissionAuthorizationService;
import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.company.Company;
import com.finemp.company.CompanyRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(prefix="finemp.finance.catalog", name="enabled", havingValue="true")
@Transactional(readOnly = true)
public class BusinessPartnerImportService {

    private final BusinessPartnerRepository partners;
    private final CompanyRepository companies;
    private final CompanyPermissionAuthorizationService permissions;
    private final PartnerWriteTransactionGuard transactions;

    public BusinessPartnerImportService(
            BusinessPartnerRepository partners,
            CompanyRepository companies,
            CompanyPermissionAuthorizationService permissions,
            PartnerWriteTransactionGuard transactions) {
        this.partners = partners;
        this.companies = companies;
        this.permissions = permissions;
        this.transactions = transactions;
    }

    public BusinessPartnerImportPreview preview(
            UUID actor,
            UUID companyId,
            BusinessPartnerImportRequest request) {
        requireManage(actor, companyId);
        return inspect(companyId, request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BusinessPartnerImportApplyResult apply(
            UUID actor,
            UUID companyId,
            BusinessPartnerImportRequest request) {
        Company company = writeOwner(actor, companyId);
        BusinessPartnerImportPreview preview = inspect(companyId, request);

        if (preview.invalid() > 0) {
            throw invalid();
        }

        int created = 0;
        int alreadyExists = 0;
        for (int index = 0; index < request.rows().size(); index++) {
            var status = preview.rows().get(index).status();
            if (status == BusinessPartnerImportStatus.ALREADY_EXISTS) {
                alreadyExists++;
                continue;
            }
            if (status != BusinessPartnerImportStatus.READY) {
                throw invalid();
            }

            BusinessPartnerProfile profile = request.rows().get(index).toProfile();
            if (partners.existsByCompanyIdAndProfileDocument(companyId, profile.document())) {
                alreadyExists++;
                continue;
            }

            partners.save(new BusinessPartner(company, profile));
            created++;
        }

        partners.flush();
        return new BusinessPartnerImportApplyResult(created, alreadyExists);
    }

    private BusinessPartnerImportPreview inspect(
            UUID companyId,
            BusinessPartnerImportRequest request) {
        if (request == null || request.rows() == null || request.rows().isEmpty()
                || request.rows().size() > 500) {
            throw invalid();
        }

        Map<String, Integer> firstRowByDocument = new HashMap<>();
        var normalizedDocuments = new ArrayList<String>(request.rows().size());
        var baseStatuses = new ArrayList<BusinessPartnerImportStatus>(request.rows().size());

        for (int index = 0; index < request.rows().size(); index++) {
            BusinessPartnerImportRow row = request.rows().get(index);
            BusinessPartnerImportStatus status = BusinessPartnerImportStatus.READY;
            String normalized = null;

            if (row == null
                    || row.personType() == null
                    || row.role() == null
                    || row.name() == null
                    || row.name().trim().length() < 2) {
                status = BusinessPartnerImportStatus.INVALID_ROW;
            } else {
                try {
                    normalized = PartnerDocument.requireValid(row.document(), row.personType());
                    row.toProfile();
                } catch (IllegalArgumentException exception) {
                    try {
                        PartnerDocument.requireValid(row.document(), row.personType());
                        status = BusinessPartnerImportStatus.INVALID_ROW;
                    } catch (IllegalArgumentException documentException) {
                        status = BusinessPartnerImportStatus.INVALID_DOCUMENT;
                    }
                }
            }

            normalizedDocuments.add(normalized);
            baseStatuses.add(status);
            if (status == BusinessPartnerImportStatus.READY && normalized != null) {
                firstRowByDocument.putIfAbsent(normalized, index);
            }
        }

        Map<String, Integer> counts = new HashMap<>();
        for (int index = 0; index < normalizedDocuments.size(); index++) {
            if (baseStatuses.get(index) == BusinessPartnerImportStatus.READY) {
                counts.merge(normalizedDocuments.get(index), 1, Integer::sum);
            }
        }

        int ready = 0;
        int existing = 0;
        int invalid = 0;
        var resultRows = new ArrayList<BusinessPartnerImportPreview.Row>(request.rows().size());

        for (int index = 0; index < request.rows().size(); index++) {
            BusinessPartnerImportRow row = request.rows().get(index);
            BusinessPartnerImportStatus status = baseStatuses.get(index);
            String normalized = normalizedDocuments.get(index);

            if (status == BusinessPartnerImportStatus.READY && counts.getOrDefault(normalized, 0) > 1) {
                status = BusinessPartnerImportStatus.CONFLICTING_DUPLICATE;
            } else if (status == BusinessPartnerImportStatus.READY
                    && partners.existsByCompanyIdAndProfileDocument(companyId, normalized)) {
                status = BusinessPartnerImportStatus.ALREADY_EXISTS;
            }

            switch (status) {
                case READY -> ready++;
                case ALREADY_EXISTS -> existing++;
                default -> invalid++;
            }

            resultRows.add(new BusinessPartnerImportPreview.Row(
                    index + 2,
                    safeName(row),
                    status));
        }

        return new BusinessPartnerImportPreview(
                ready,
                existing,
                invalid,
                java.util.List.copyOf(resultRows));
    }

    private Company writeOwner(UUID actor, UUID companyId) {
        requireManage(actor, companyId);
        transactions.requireReadCommitted();
        Company company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        requireManage(actor, companyId);
        return company;
    }

    private void requireManage(UUID actor, UUID companyId) {
        if (actor == null
                || companyId == null
                || !permissions.hasFreshPermission(
                        actor,
                        companyId,
                        CompanyPermission.BUSINESS_PARTNER_MANAGE)) {
            throw new OrganizationAccessDeniedException();
        }
    }

    private static String safeName(BusinessPartnerImportRow row) {
        if (row == null || row.name() == null) return "";
        String value = row.name().trim();
        return value.length() <= 120 ? value : value.substring(0, 120);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Importação de clientes e fornecedores inválida.");
    }
}
