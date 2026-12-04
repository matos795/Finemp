package com.finemp.finance.reporting.balance;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = ManagerialBalanceAdjustmentController.class)
public class ManagerialBalanceAdjustmentExceptionHandler {

    @ExceptionHandler({
            IllegalArgumentException.class,
            ConstraintViolationException.class,
            HandlerMethodValidationException.class,
            MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    ProblemDetail invalid(Exception ignored) {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Complemento patrimonial gerencial inválido.",
                "INVALID_MANAGERIAL_BALANCE_ADJUSTMENT");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        return problem(
                HttpStatus.FORBIDDEN,
                "Sem permissão para o Balanço desta empresa.",
                "MANAGERIAL_BALANCE_ACCESS_DENIED");
    }

    @ExceptionHandler(SaasResourceNotFoundException.class)
    ProblemDetail missing() {
        return problem(
                HttpStatus.NOT_FOUND,
                "Complemento patrimonial gerencial não encontrado.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_NOT_FOUND");
    }

    @ExceptionHandler(ManagerialBalanceAdjustmentConflictException.class)
    ProblemDetail stale() {
        return problem(
                HttpStatus.CONFLICT,
                "O complemento patrimonial foi alterado. Consulte o estado atual.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_STALE_VERSION");
    }

    @ExceptionHandler({
            DataIntegrityViolationException.class,
            OptimisticLockingFailureException.class
    })
    ProblemDetail concurrent() {
        return problem(
                HttpStatus.CONFLICT,
                "O complemento patrimonial conflita com o estado atual.",
                "MANAGERIAL_BALANCE_ADJUSTMENT_CONFLICT");
    }

    private ProblemDetail problem(HttpStatus status, String message, String code) {
        var result = ProblemDetail.forStatusAndDetail(status, message);
        result.setProperty("code", code);
        return result;
    }
}
