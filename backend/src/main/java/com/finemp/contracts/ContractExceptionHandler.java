package com.finemp.contracts;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import com.finemp.finance.entry.FinancialEntryCommandConflictException;
import com.finemp.finance.period.FinancialPeriodClosedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackages = "com.finemp.contracts")
public class ContractExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentNotValidException.class})
    ProblemDetail invalid() {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Confira os dados do contrato.");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied(OrganizationAccessDeniedException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                exception.getMessage());
    }

    @ExceptionHandler(SaasResourceNotFoundException.class)
    ProblemDetail notFound(SaasResourceNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                exception.getMessage());
    }

    @ExceptionHandler(FinancialPeriodClosedException.class)
    ProblemDetail financialPeriodClosed() {
        var detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "Um dos períodos financeiros afetados está fechado.");
        detail.setProperty("code", "FINANCIAL_PERIOD_CLOSED");
        return detail;
    }

    @ExceptionHandler(FinancialEntryCommandConflictException.class)
    ProblemDetail financialConflict(FinancialEntryCommandConflictException exception) {
        var detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "O lançamento financeiro conflita com o estado atual.");
        detail.setProperty("code", exception.getReason().name());
        return detail;
    }

    @ExceptionHandler({DataIntegrityViolationException.class, PessimisticLockingFailureException.class})
    ProblemDetail financialConcurrent() {
        var detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "Dados financeiros vinculados ou alterados. Consulte o estado atual.");
        detail.setProperty("code", "FINANCIAL_ENTRY_CONFLICT");
        return detail;
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, QueryTimeoutException.class})
    ProblemDetail financialUnavailable() {
        var detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Escrita financeira indisponível. Tente novamente.");
        detail.setProperty("code", "FINANCIAL_ENTRY_COMMAND_UNAVAILABLE");
        return detail;
    }

    @ExceptionHandler(ContractConflictException.class)
    ProblemDetail conflict(ContractConflictException exception) {
        var detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                exception.getMessage());
        detail.setProperty(
                "code",
                switch (exception.reason()) {
                    case REFERENCED_PARTNER_CHANGE -> "CONTRACT_REFERENCED_PARTNER_CHANGE";
                    case AMOUNT_LOCKED_BY_ADJUSTMENTS -> "CONTRACT_AMOUNT_LOCKED_BY_ADJUSTMENTS";
                    case CONTRACT_HAS_HISTORY -> "CONTRACT_HAS_HISTORY";
                    case STALE_VERSION -> "CONTRACT_STALE_VERSION";
                });
        return detail;
    }
}
