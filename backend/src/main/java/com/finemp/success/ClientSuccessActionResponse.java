package com.finemp.success;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ClientSuccessActionResponse(
        UUID id,
        String title,
        String description,
        String responsible,
        ClientSuccessActionStatus status,
        LocalDate startOn,
        LocalDate dueOn,
        Instant completedAt,
        String notes,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static ClientSuccessActionResponse from(ClientSuccessAction action) {
        return new ClientSuccessActionResponse(
                action.getId(),
                action.getTitle(),
                action.getDescription(),
                action.getResponsible(),
                action.getStatus(),
                action.getStartOn(),
                action.getDueOn(),
                action.getCompletedAt(),
                action.getNotes(),
                action.getVersion(),
                action.getCreatedAt(),
                action.getUpdatedAt());
    }
}
