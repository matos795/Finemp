package com.finemp.success;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/client-success/actions")
public class ClientSuccessActionController {

    private final ClientSuccessActionService service;

    public ClientSuccessActionController(ClientSuccessActionService service) {
        this.service = service;
    }

    @GetMapping
    public PagedResponse<ClientSuccessActionResponse> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam(required = false) ClientSuccessActionStatus status,
            @RequestParam(defaultValue = "") String responsible,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.list(actor.getUserAccountId(), companyId, status, responsible, page, size);
    }

    @GetMapping("/summary")
    public java.util.List<ClientSuccessResponsibleSummary> summary(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId) {
        return service.summary(actor.getUserAccountId(), companyId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClientSuccessActionResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody ClientSuccessActionCreateRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{actionId}")
    public ClientSuccessActionResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID actionId,
            @Valid @RequestBody ClientSuccessActionUpdateRequest request) {
        return service.update(actor.getUserAccountId(), companyId, actionId, request);
    }

    @DeleteMapping("/{actionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID actionId,
            @RequestParam long expectedVersion) {
        service.delete(actor.getUserAccountId(), companyId, actionId, expectedVersion);
    }
}
