package com.finemp.success;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/client-success/decisions")
public class ClosingDecisionController {

    private final ClosingDecisionService service;

    public ClosingDecisionController(ClosingDecisionService service) {
        this.service = service;
    }

    @GetMapping
    public List<ClosingDecisionResponse> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId) {
        return service.list(actor.getUserAccountId(), companyId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClosingDecisionResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody ClosingDecisionCreateRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{decisionId}")
    public ClosingDecisionResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID decisionId,
            @Valid @RequestBody ClosingDecisionUpdateRequest request) {
        return service.update(actor.getUserAccountId(), companyId, decisionId, request);
    }

    @DeleteMapping("/{decisionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID decisionId,
            @RequestParam long expectedVersion) {
        service.delete(actor.getUserAccountId(), companyId, decisionId, expectedVersion);
    }
}
