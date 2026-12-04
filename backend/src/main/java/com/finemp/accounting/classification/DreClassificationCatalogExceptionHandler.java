package com.finemp.accounting.classification;

import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = {
        CompanyDreClassificationController.class,
        AccountingAccountClassificationController.class
})
public class DreClassificationCatalogExceptionHandler {

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ResponseEntity<Map<String, String>> denied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Map.of("code", "DRE_CLASSIFICATION_ACCESS_DENIED"));
    }

    @ExceptionHandler(DreClassificationNotFoundException.class)
    ResponseEntity<Map<String, String>> missing() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("code", "DRE_CLASSIFICATION_NOT_FOUND"));
    }

    @ExceptionHandler(DreClassificationConflictException.class)
    ResponseEntity<Map<String, String>> conflict(DreClassificationConflictException exception) {
        String code = exception.reason() == DreClassificationConflictException.Reason.STALE_VERSION
                ? "DRE_CLASSIFICATION_STALE_VERSION"
                : "DRE_CLASSIFICATION_INACTIVE";
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", code));
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ObjectOptimisticLockingFailureException.class})
    ResponseEntity<Map<String, String>> concurrent() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("code", "DRE_CLASSIFICATION_CONFLICT"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID_DRE_CLASSIFICATION"));
    }
}
