package com.finemp.finance.reporting.balance;

import com.finemp.administration.OrganizationAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(assignableTypes = ManagerialBalanceSheetReadController.class)
public class ManagerialBalanceSheetReadExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid() {
        return problem(
                HttpStatus.BAD_REQUEST,
                "Data-base do Balanço inválida.",
                "INVALID_MANAGERIAL_BALANCE_SHEET");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        return problem(
                HttpStatus.FORBIDDEN,
                "Sem permissão para visualizar o Balanço desta empresa.",
                "MANAGERIAL_BALANCE_SHEET_ACCESS_DENIED");
    }

    private static ProblemDetail problem(
            HttpStatus status,
            String detail,
            String code) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
