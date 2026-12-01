package com.finemp.accounting.classification.importing;

import com.finemp.administration.PagedResponse;
import com.finemp.security.UserAccountPrincipal;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public final class GestaoClassificationImportController {
    private final GestaoClassificationImportService service;
    private final AccountingClassificationImportHistoryService history;

    public GestaoClassificationImportController(
            GestaoClassificationImportService service,
            AccountingClassificationImportHistoryService history) {
        this.service = service;
        this.history = history;
    }


    @GetMapping(path = "/api/companies/{companyId}/accounting-classification-import/batches")
    public PagedResponse<AccountingClassificationImportBatchResponse> history(
            @PathVariable UUID companyId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserAccountPrincipal principal) {
        if (principal == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required.");
        }
        return history.list(principal.getUserAccountId(), companyId, page, size);
    }

    @PostMapping(path = "/api/companies/{companyId}/accounting-classification-import/batches/{batchId}/revert")
    public AccountingClassificationImportBatchResponse revert(
            @PathVariable UUID companyId,
            @PathVariable UUID batchId,
            @AuthenticationPrincipal UserAccountPrincipal principal) {
        if (principal == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required.");
        }
        return history.revert(principal.getUserAccountId(), companyId, batchId);
    }

    @PostMapping(
            path = "/api/companies/{companyId}/accounting-classification-import/preview",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GestaoClassificationPreviewResponse preview(
            @PathVariable UUID companyId,
            @RequestParam UUID accountingSourceId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal UserAccountPrincipal principal) {
        if (principal == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required.");
        }
        return service.preview(
                principal.getUserAccountId(),
                companyId,
                accountingSourceId,
                bytes(file));
    }

    @PostMapping(
            path = "/api/companies/{companyId}/accounting-classification-import/confirm",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GestaoClassificationImportReceipt confirm(
            @PathVariable UUID companyId,
            @RequestParam UUID accountingSourceId,
            @RequestParam String expectedFileSha256,
            @RequestParam String expectedPreviewFingerprint,
            @RequestParam(defaultValue = "false") boolean allowReclassification,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal UserAccountPrincipal principal) {
        if (principal == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required.");
        }
        return service.confirm(
                principal.getUserAccountId(),
                companyId,
                accountingSourceId,
                expectedFileSha256,
                expectedPreviewFingerprint,
                allowReclassification,
                bytes(file));
    }

    private byte[] bytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw new GestaoClassificationImportException(
                    GestaoClassificationImportException.Reason.INVALID_FILE,
                    "Não foi possível ler o arquivo enviado.");
        }
    }
}
