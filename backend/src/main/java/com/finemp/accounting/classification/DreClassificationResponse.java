package com.finemp.accounting.classification;

import java.util.UUID;

public record DreClassificationResponse(
        UUID id,
        String dreClassification,
        String dreOpenClassification,
        String ebitdaClassification,
        boolean active,
        boolean systemSeed,
        long version) {

    public static DreClassificationResponse from(DreClassification classification) {
        return new DreClassificationResponse(
                classification.getId(),
                classification.getDreClassification(),
                classification.getDreOpenClassification(),
                classification.getEbitdaClassification(),
                classification.isActive(),
                classification.isSystemSeed(),
                classification.getVersion());
    }
}
