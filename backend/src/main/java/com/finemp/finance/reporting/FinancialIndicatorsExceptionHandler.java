package com.finemp.finance.reporting;

import com.finemp.administration.OrganizationAccessDeniedException;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = FinancialIndicatorsController.class)
public class FinancialIndicatorsExceptionHandler {

    @ExceptionHandler({
            IllegalArgumentException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<?> invalid() {
        return result(HttpStatus.BAD_REQUEST, "INVALID_FINANCIAL_INDICATORS");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ResponseEntity<?> denied() {
        return result(HttpStatus.FORBIDDEN, "FINANCIAL_INDICATORS_ACCESS_DENIED");
    }

    private ResponseEntity<?> result(HttpStatus status, String code) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("code", code));
    }
}
