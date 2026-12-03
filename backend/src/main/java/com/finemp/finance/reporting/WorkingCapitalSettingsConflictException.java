package com.finemp.finance.reporting;

public class WorkingCapitalSettingsConflictException extends RuntimeException {
    WorkingCapitalSettingsConflictException() {
        super("A configuração de capital de giro foi alterada por outra pessoa.");
    }
}
