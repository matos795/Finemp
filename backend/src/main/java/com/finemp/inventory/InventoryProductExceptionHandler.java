package com.finemp.inventory;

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

@RestControllerAdvice(assignableTypes = InventoryProductController.class)
public class InventoryProductExceptionHandler {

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
        return problem(HttpStatus.BAD_REQUEST,
                "Parâmetros de produto de estoque inválidos.",
                "INVALID_INVENTORY_PRODUCT");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN,
                "Sem permissão de estoque para esta empresa.",
                "INVENTORY_ACCESS_DENIED");
    }

    @ExceptionHandler(SaasResourceNotFoundException.class)
    ProblemDetail missing() {
        return problem(HttpStatus.NOT_FOUND,
                "Produto de estoque não encontrado.",
                "INVENTORY_PRODUCT_NOT_FOUND");
    }

    @ExceptionHandler(InventoryProductConflictException.class)
    ProblemDetail conflict(InventoryProductConflictException exception) {
        return problem(HttpStatus.CONFLICT,
                "A operação conflita com o estado atual do produto.",
                switch (exception.reason()) {
                    case STALE_VERSION -> "INVENTORY_PRODUCT_STALE_VERSION";
                    case DUPLICATE_SKU -> "INVENTORY_PRODUCT_DUPLICATE_SKU";
                });
    }

    @ExceptionHandler(InventoryAdjustmentConflictException.class)
    ProblemDetail initialStockConflict() {
        return problem(HttpStatus.CONFLICT,
                "O saldo inicial conflita com o histórico de estoque.",
                "INVENTORY_INITIAL_STOCK_CONFLICT");
    }

    @ExceptionHandler({
            DataIntegrityViolationException.class,
            OptimisticLockingFailureException.class
    })
    ProblemDetail concurrent() {
        return problem(HttpStatus.CONFLICT,
                "O produto está duplicado ou foi alterado. Consulte o estado atual.",
                "INVENTORY_PRODUCT_CONFLICT");
    }

    private ProblemDetail problem(HttpStatus status, String message, String code) {
        var result = ProblemDetail.forStatusAndDetail(status, message);
        result.setProperty("code", code);
        return result;
    }
}
