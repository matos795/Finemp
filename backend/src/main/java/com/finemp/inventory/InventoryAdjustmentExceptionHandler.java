package com.finemp.inventory;

import com.finemp.administration.OrganizationAccessDeniedException;
import com.finemp.administration.SaasResourceNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.*;

@RestControllerAdvice(assignableTypes = InventoryAdjustmentController.class)
public class InventoryAdjustmentExceptionHandler {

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
                "Parâmetros de ajuste de estoque inválidos.",
                "INVALID_INVENTORY_ADJUSTMENT");
    }

    @ExceptionHandler(OrganizationAccessDeniedException.class)
    ProblemDetail denied() {
        return problem(
                HttpStatus.FORBIDDEN,
                "Sem permissão de estoque para esta empresa.",
                "INVENTORY_ACCESS_DENIED");
    }

    @ExceptionHandler(SaasResourceNotFoundException.class)
    ProblemDetail missing() {
        return problem(
                HttpStatus.NOT_FOUND,
                "Ajuste ou produto de estoque não encontrado.",
                "INVENTORY_ADJUSTMENT_NOT_FOUND");
    }

    @ExceptionHandler(InventoryAdjustmentConflictException.class)
    ProblemDetail conflict(InventoryAdjustmentConflictException exception) {
        return switch (exception.reason()) {
            case NEGATIVE_HISTORY -> problem(
                    HttpStatus.CONFLICT,
                    "A operação criaria saldo de estoque negativo no histórico.",
                    "INVENTORY_NEGATIVE_HISTORY");
            case COST_HISTORY_INVALID -> problem(
                    HttpStatus.CONFLICT,
                    "A operação deixaria uma entrada sem custo médio anterior válido.",
                    "INVENTORY_COST_HISTORY_INVALID");
            case STALE_VERSION -> problem(
                    HttpStatus.CONFLICT,
                    "O ajuste foi alterado. Consulte o estado atual.",
                    "INVENTORY_ADJUSTMENT_STALE_VERSION");
            case INACTIVE_PRODUCT -> problem(
                    HttpStatus.CONFLICT,
                    "Não é possível registrar novo ajuste em produto inativo.",
                    "INVENTORY_ADJUSTMENT_INACTIVE_PRODUCT");
        };
    }

    @ExceptionHandler({
            DataIntegrityViolationException.class,
            OptimisticLockingFailureException.class
    })
    ProblemDetail concurrent() {
        return problem(
                HttpStatus.CONFLICT,
                "O ajuste conflita com o estado atual. Consulte novamente.",
                "INVENTORY_ADJUSTMENT_CONFLICT");
    }

    private ProblemDetail problem(HttpStatus status, String message, String code) {
        var result = ProblemDetail.forStatusAndDetail(status, message);
        result.setProperty("code", code);
        return result;
    }
}
