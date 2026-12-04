package com.finemp.success;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.PagedResponse;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.CompanyRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ClientSuccessActionService {

    private final ClientSuccessActionRepository actions;
    private final ClosingDecisionRepository decisions;
    private final CompanyRepository companies;
    private final ClientSuccessAuthorization authorization;
    private final Clock clock;

    public ClientSuccessActionService(
            ClientSuccessActionRepository actions,
            ClosingDecisionRepository decisions,
            CompanyRepository companies,
            ClientSuccessAuthorization authorization,
            Clock clock) {
        this.actions = actions;
        this.decisions = decisions;
        this.companies = companies;
        this.authorization = authorization;
        this.clock = clock;
    }

    public PagedResponse<ClientSuccessActionResponse> list(
            UUID actorId,
            UUID companyId,
            ClientSuccessActionStatus status,
            String responsible,
            int page,
            int size) {

        authorization.requireRead(actorId, companyId);
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Paginação de ações inválida.");
        }

        String normalizedResponsible = responsible == null ? "" : responsible.trim();
        if (normalizedResponsible.length() > 160) {
            throw new IllegalArgumentException("Filtro de responsável inválido.");
        }

        var result = actions.search(
                companyId,
                status,
                normalizedResponsible,
                PageRequest.of(
                        page,
                        size,
                        Sort.by(Sort.Order.asc("status"), Sort.Order.asc("dueOn"), Sort.Order.asc("id"))));

        return PagedResponse.from(result, ClientSuccessActionResponse::from);
    }

    public java.util.List<ClientSuccessResponsibleSummary> summary(
            UUID actorId,
            UUID companyId) {

        authorization.requireRead(actorId, companyId);
        return actions.summarizeByResponsible(
                companyId,
                ClientSuccessActionStatus.OPEN,
                ClientSuccessActionStatus.IN_PROGRESS,
                ClientSuccessActionStatus.DONE,
                ClientSuccessActionStatus.CANCELED);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClientSuccessActionResponse create(
            UUID actorId,
            UUID companyId,
            ClientSuccessActionCreateRequest request) {

        authorization.requireManage(actorId, companyId);
        var company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        authorization.requireManage(actorId, companyId);

        var action = new ClientSuccessAction(
                company,
                request.title(),
                request.description(),
                request.responsible(),
                request.startOn(),
                request.dueOn(),
                request.notes(),
                clock.instant());
        action.linkDecision(decision(companyId, request.decisionId()));

        return ClientSuccessActionResponse.from(actions.saveAndFlush(action));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClientSuccessActionResponse update(
            UUID actorId,
            UUID companyId,
            UUID actionId,
            ClientSuccessActionUpdateRequest request) {

        authorization.requireManage(actorId, companyId);
        var action = locked(companyId, actionId);
        authorization.requireManage(actorId, companyId);
        requireVersion(action.getVersion(), request.expectedVersion());

        action.replace(
                request.title(),
                request.description(),
                request.responsible(),
                request.status(),
                request.startOn(),
                request.dueOn(),
                request.notes(),
                clock.instant());
        action.linkDecision(decision(companyId, request.decisionId()));

        actions.flush();
        return ClientSuccessActionResponse.from(action);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(
            UUID actorId,
            UUID companyId,
            UUID actionId,
            long expectedVersion) {

        authorization.requireManage(actorId, companyId);
        var action = locked(companyId, actionId);
        authorization.requireManage(actorId, companyId);
        requireVersion(action.getVersion(), expectedVersion);

        actions.delete(action);
        actions.flush();
    }

    private ClosingDecision decision(UUID companyId, UUID decisionId) {
        if (decisionId == null) return null;
        return decisions.findByIdAndCompanyId(decisionId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Decisão de fechamento"));
    }

    private ClientSuccessAction locked(UUID companyId, UUID actionId) {
        return actions.findLockedByIdAndCompanyId(actionId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Ação de sucesso do cliente"));
    }

    private static void requireVersion(long current, Long expected) {
        if (expected == null || expected < 0) {
            throw new IllegalArgumentException("Versão esperada da ação inválida.");
        }
        if (current != expected) {
            throw new ClientSuccessConflictException(ClientSuccessConflictException.Reason.STALE_VERSION);
        }
    }
}
