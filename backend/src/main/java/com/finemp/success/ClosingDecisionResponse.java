package com.finemp.success;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ClosingDecisionResponse(
        UUID id,
        LocalDate decisionOn,
        String objective,
        String responsible,
        ClosingDecisionStatus status,
        LocalDate startOn,
        LocalDate endOn,
        String notes,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static ClosingDecisionResponse from(ClosingDecision decision) {
        return new ClosingDecisionResponse(
                decision.getId(),
                decision.getDecisionOn(),
                decision.getObjective(),
                decision.getResponsible(),
                decision.getStatus(),
                decision.getStartOn(),
                decision.getEndOn(),
                decision.getNotes(),
                decision.getVersion(),
                decision.getCreatedAt(),
                decision.getUpdatedAt());
    }
}
