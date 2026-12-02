package com.finemp.finance.reporting;

import com.finemp.administration.OrganizationAccessDeniedException;
import org.springframework.http.*;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes={MonthlyCashTotalsController.class,CashTitlesReadController.class,MonthlyCashFlowStatementController.class})
public class MonthlyCashTotalsExceptionHandler {
    @ExceptionHandler({IllegalArgumentException.class,MissingServletRequestParameterException.class,MethodArgumentTypeMismatchException.class}) ResponseEntity<?> invalid(){return result(HttpStatus.BAD_REQUEST,"INVALID_MONTHLY_CASH_TOTALS");}
    @ExceptionHandler(com.finemp.administration.SaasResourceNotFoundException.class) ResponseEntity<?> notFound(){return result(HttpStatus.NOT_FOUND,"MONTHLY_CASH_CENTER_NOT_FOUND");}
    @ExceptionHandler(OrganizationAccessDeniedException.class) ResponseEntity<?> denied(){return result(HttpStatus.FORBIDDEN,"MONTHLY_CASH_ACCESS_DENIED");}
    private ResponseEntity<?> result(HttpStatus status,String code){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(java.util.Map.of("code",code));}
}
