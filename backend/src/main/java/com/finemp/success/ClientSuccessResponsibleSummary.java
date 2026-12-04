package com.finemp.success;

public record ClientSuccessResponsibleSummary(
        String responsible,
        Long open,
        Long inProgress,
        Long done,
        Long canceled,
        Long total) {
}
