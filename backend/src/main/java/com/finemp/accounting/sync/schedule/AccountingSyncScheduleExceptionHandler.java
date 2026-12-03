package com.finemp.accounting.sync.schedule;

import com.finemp.administration.OrganizationAccessDeniedException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice(assignableTypes = AccountingSyncScheduleController.class)
public class AccountingSyncScheduleExceptionHandler {

    @ExceptionHandler(AccountingSyncScheduleConflictException.class)
    ProblemDetail conflict(AccountingSyncScheduleConflictException exception) {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "A configuração foi alterada. Recarregue o estado atual.");
        problem.setProperty("code", exception.reason().name());
        return problem;
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentNotValidException.class,
            ConstraintViolationException.class,
            HandlerMethodValidationException.class
    })
    ProblemDetail invalid() {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Configuração de sincronização programada inválida.");
        problem.setProperty("code", "INVALID_SYNC_SCHEDULE");
        return problem;
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                "Acesso à sincronização programada não autorizado.");
        problem.setProperty("code", "SYNC_SCHEDULE_ACCESS_DENIED");
        return problem;
    }
}
