package com.finemp.success;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.company.CompanyRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ClosingDecisionService {

    private final ClosingDecisionRepository decisions;
    private final ClientSuccessActionRepository actions;
    private final CompanyRepository companies;
    private final ClientSuccessAuthorization authorization;

    public ClosingDecisionService(
            ClosingDecisionRepository decisions,
            ClientSuccessActionRepository actions,
            CompanyRepository companies,
            ClientSuccessAuthorization authorization) {
        this.decisions = decisions;
        this.actions = actions;
        this.companies = companies;
        this.authorization = authorization;
    }

    public List<ClosingDecisionResponse> list(UUID actorId, UUID companyId) {
        authorization.requireRead(actorId, companyId);
        return decisions.findAllByCompanyIdOrderByDecisionOnDescIdDesc(companyId)
                .stream()
                .map(ClosingDecisionResponse::from)
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClosingDecisionResponse create(
            UUID actorId,
            UUID companyId,
            ClosingDecisionCreateRequest request) {
        authorization.requireManage(actorId, companyId);
        var company = companies.findLockedById(companyId)
                .orElseThrow(OrganizationAccessDeniedException::new);
        authorization.requireManage(actorId, companyId);

        var decision = new ClosingDecision(
                company,
                request.decisionOn(),
                request.objective(),
                request.responsible(),
                request.startOn(),
                request.endOn(),
                request.notes());

        return ClosingDecisionResponse.from(decisions.saveAndFlush(decision));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClosingDecisionResponse update(
            UUID actorId,
            UUID companyId,
            UUID decisionId,
            ClosingDecisionUpdateRequest request) {
        authorization.requireManage(actorId, companyId);
        var decision = locked(companyId, decisionId);
        authorization.requireManage(actorId, companyId);
        requireVersion(decision.getVersion(), request.expectedVersion());

        decision.replace(
                request.decisionOn(),
                request.objective(),
                request.responsible(),
                request.status(),
                request.startOn(),
                request.endOn(),
                request.notes());

        decisions.flush();
        return ClosingDecisionResponse.from(decision);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(
            UUID actorId,
            UUID companyId,
            UUID decisionId,
            long expectedVersion) {
        authorization.requireManage(actorId, companyId);
        var decision = locked(companyId, decisionId);
        authorization.requireManage(actorId, companyId);
        requireVersion(decision.getVersion(), expectedVersion);

        if (actions.existsByDecisionIdAndCompanyId(decisionId, companyId)) {
            throw new ClientSuccessConflictException(
                    ClientSuccessConflictException.Reason.DECISION_HAS_ACTIONS);
        }

        decisions.delete(decision);
        decisions.flush();
    }

    private ClosingDecision locked(UUID companyId, UUID decisionId) {
        return decisions.findLockedByIdAndCompanyId(decisionId, companyId)
                .orElseThrow(() -> new SaasResourceNotFoundException("Decisão de fechamento"));
    }

    private static void requireVersion(long current, Long expected) {
        if (expected == null || expected < 0) {
            throw new IllegalArgumentException("Versão esperada da decisão inválida.");
        }
        if (current != expected) {
            throw new ClientSuccessConflictException(
                    ClientSuccessConflictException.Reason.STALE_VERSION);
        }
    }
}
