package com.finemp.accounting.classification.importing;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = GestaoClassificationImportController.class)
public final class GestaoClassificationImportExceptionHandler {

    @ExceptionHandler(GestaoClassificationImportException.class)
    ResponseEntity<Map<String, String>> handle(GestaoClassificationImportException failure) {
        HttpStatus status = switch (failure.reason()) {
            case RESOURCE_LIMIT -> HttpStatus.PAYLOAD_TOO_LARGE;
            case SOURCE_NOT_AVAILABLE, IMPORT_BATCH_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case PREVIEW_FILE_MISMATCH, PREVIEW_CHANGED, BLOCKING_ISSUES,
                    RECLASSIFICATION_CONFIRMATION_REQUIRED, IMPORT_ALREADY_REVERTED,
                    IMPORT_REVERT_CONFLICT -> HttpStatus.CONFLICT;
            case INVALID_FILE, INVALID_LAYOUT -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status).body(Map.of(
                "code", failure.reason().name(),
                "message", failure.getMessage()));
    }
}
