package com.finemp.accounting.classification.importing;

public record GestaoPlanoQRow(
        int sourceRow,
        String accountKey,
        String dreClassification,
        String dreOpenClassification,
        String ebitdaClassification) {
}
