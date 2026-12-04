package com.finemp.closing;

import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;

public record ClosingChecklistResponse(
        UUID id,
        String competence,
        String title,
        ClosingChecklistStatus status,
        String responsible,
        String notes,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static ClosingChecklistResponse from(ClosingChecklistItem item) {
        return new ClosingChecklistResponse(
                item.getId(),
                YearMonth.from(item.getCompetenceMonth()).toString(),
                item.getTitle(),
                item.getStatus(),
                item.getResponsible(),
                item.getNotes(),
                item.getVersion(),
                item.getCreatedAt(),
                item.getUpdatedAt());
    }
}
