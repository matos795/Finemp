package com.finemp.closing;

import com.finemp.security.UserAccountPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/companies/{companyId}/closing-checklist")
public class ClosingChecklistController {

    private final ClosingChecklistService service;

    public ClosingChecklistController(ClosingChecklistService service) {
        this.service = service;
    }

    @GetMapping
    public List<ClosingChecklistResponse> list(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @RequestParam String competence) {
        return service.list(actor.getUserAccountId(), companyId, competence);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClosingChecklistResponse create(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @Valid @RequestBody ClosingChecklistCreateRequest request) {
        return service.create(actor.getUserAccountId(), companyId, request);
    }

    @PutMapping("/{itemId}")
    public ClosingChecklistResponse update(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID itemId,
            @Valid @RequestBody ClosingChecklistUpdateRequest request) {
        return service.update(actor.getUserAccountId(), companyId, itemId, request);
    }

    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal UserAccountPrincipal actor,
            @PathVariable UUID companyId,
            @PathVariable UUID itemId,
            @RequestParam long expectedVersion) {
        service.delete(actor.getUserAccountId(), companyId, itemId, expectedVersion);
    }
}
