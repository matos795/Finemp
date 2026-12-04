package com.finemp.finance.reporting;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = ManagerialBalanceAdjustmentController.class)
public class ManagerialBalanceAdjustmentExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    ProblemDetail invalid() {
        return problem(HttpStatus.BAD_REQUEST,
                "Parâmetros de complemento patrimonial inválidos.",
                "INVALID_MANAGERIAL_BALANCE_ADJUSTMENT");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN,
                "Sem permissão para o Balanço desta empresa.",
                "BALANCE_SHEET_ACCESS_DENIED");
    }

    @ExceptionHandler(SaasResourceNotFoundException.class)
    ProblemDetail missing() {
        return problem(HttpStatus.NOT_FOUND,
                "Complemento patrimonial não encontrado.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_NOT_FOUND");
    }

    @ExceptionHandler(ManagerialBalanceAdjustmentConflictException.class)
    ProblemDetail stale() {
        return problem(HttpStatus.CONFLICT,
                "O complemento patrimonial foi alterado. Consulte o estado atual.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_STALE_VERSION");
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    ProblemDetail conflict() {
        return problem(HttpStatus.CONFLICT,
                "O complemento patrimonial conflita com o estado atual.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_CONFLICT");
    }

    private ProblemDetail problem(HttpStatus status, String message, String code) {
        var result = ProblemDetail.forStatusAndDetail(status, message);
        result.setProperty("code", code);
        return result;
    }
}
