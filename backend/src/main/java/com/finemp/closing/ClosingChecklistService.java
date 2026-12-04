package com.finemp.closing;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.CompanyRepository;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ClosingChecklistService {

    private final ClosingChecklistItemRepository items;
    private final CompanyRepository companies;
    private final ClosingChecklistAuthorization authorization;

    public ClosingChecklistService(
            ClosingChecklistItemRepository items,
            CompanyRepository companies,
            ClosingChecklistAuthorization authorization) {
        this.items = items;
        this.companies = companies;
        this.authorization = authorization;
    }

    public List<ClosingChecklistResponse> list(
            UUID actorId,
            UUID companyId,
            String competence) {

        authorization.requireRead(actorId, companyId);
        var month = competence(competence);

        return items.findAllByCompanyIdAndCompetenceMonthOrderByCreatedAtAscIdAsc(
                        companyId,
                        month.atDay(1))
                .stream()
                .map(ClosingChecklistResponse::from)
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClosingChecklistResponse create(
            UUID actorId,
            UUID companyId,
            ClosingChecklistCreateRequest request) {

        authorization.requireManage(actorId, companyId);
        var month = competence(request.competence());
        var company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        authorization.requireManage(actorId, companyId);

        var item = new ClosingChecklistItem(
                company,
                month.atDay(1),
                request.title(),
                request.responsible(),
                request.notes());

        return ClosingChecklistResponse.from(items.saveAndFlush(item));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClosingChecklistResponse update(
            UUID actorId,
            UUID companyId,
            UUID itemId,
            ClosingChecklistUpdateRequest request) {

        authorization.requireManage(actorId, companyId);
        var item = locked(companyId, itemId);
        authorization.requireManage(actorId, companyId);
        requireVersion(item.getVersion(), request.expectedVersion());

        item.replace(
                request.title(),
                request.status(),
                request.responsible(),
                request.notes());

        items.flush();
        return ClosingChecklistResponse.from(item);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(
            UUID actorId,
            UUID companyId,
            UUID itemId,
            long expectedVersion) {

        authorization.requireManage(actorId, companyId);
        var item = locked(companyId, itemId);
        authorization.requireManage(actorId, companyId);
        requireVersion(item.getVersion(), expectedVersion);

        items.delete(item);
        items.flush();
    }

    private ClosingChecklistItem locked(UUID companyId, UUID itemId) {
        return items.findLockedByIdAndCompanyId(itemId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Item do checklist"));
    }

    private static YearMonth competence(String raw) {
        try {
            if (raw == null || !raw.matches("\\d{4}-\\d{2}")) {
                throw new IllegalArgumentException("Competência do checklist inválida.");
            }
            return YearMonth.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Competência do checklist inválida.", exception);
        }
    }

    private static void requireVersion(long current, Long expected) {
        if (expected == null || expected < 0) {
            throw new IllegalArgumentException("Versão esperada do checklist inválida.");
        }
        if (current != expected) {
            throw new ClosingChecklistConflictException(
                    ClosingChecklistConflictException.Reason.STALE_VERSION);
        }
    }
}
